package com.shyid.points.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shyid.admin.mapper.SettingMapper;
import com.shyid.admin.model.Setting;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.model.App;
import com.shyid.common.error.ApiException;
import com.shyid.common.ratelimit.RateLimitService;
import com.shyid.common.web.PageResponse;
import com.shyid.points.dto.AdminAdjustRequest;
import com.shyid.points.dto.CheckinResponse;
import com.shyid.points.dto.InternalPointsChangeRequest;
import com.shyid.points.dto.InternalPointsChangeResponse;
import com.shyid.points.dto.InternalPointsRefundRequest;
import com.shyid.points.dto.PointTransactionItem;
import com.shyid.points.dto.PointsBalanceResponse;
import com.shyid.points.mapper.PointAccountMapper;
import com.shyid.points.mapper.PointTransactionMapper;
import com.shyid.points.model.PointAccount;
import com.shyid.points.model.PointTransaction;
import com.shyid.user.mapper.UserMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Points orchestration (S3, design 6.x). Idempotency keys are unique per app
 * scope (idem_scope = ifnull(app_id, '')); replays validate the original
 * parameters and never double-credit. Spend is subject to per-call / per-day /
 * per-minute limits from apps.settings with a global default. The VIP
 * multiplier hook is wired in S4; until then awards record multiplier 1.
 */
@Service
public class PointsService {

    static final String SCOPE_PLATFORM = null;

    private static final ZoneId CHECKIN_ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter CHECKIN_DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final int CHECKIN_RATE_LIMIT_PER_MINUTE = 5;
    private static final int MAX_LEDGER_PAGE_SIZE = 200;

    private final PointsLedgerService ledger;
    private final PointAccountMapper accountMapper;
    private final PointTransactionMapper transactionMapper;
    private final SettingMapper settingMapper;
    private final AppMapper appMapper;
    private final UserMapper userMapper;
    private final RateLimitService rateLimitService;
    private final com.shyid.vip.service.VipService vipService;

    public PointsService(PointsLedgerService ledger,
                         PointAccountMapper accountMapper,
                         PointTransactionMapper transactionMapper,
                         SettingMapper settingMapper,
                         AppMapper appMapper,
                         UserMapper userMapper,
                         RateLimitService rateLimitService,
                         com.shyid.vip.service.VipService vipService) {
        this.ledger = ledger;
        this.accountMapper = accountMapper;
        this.transactionMapper = transactionMapper;
        this.settingMapper = settingMapper;
        this.appMapper = appMapper;
        this.userMapper = userMapper;
        this.rateLimitService = rateLimitService;
        this.vipService = vipService;
    }

    // ---------- reads ----------

    public PointsBalanceResponse balance(String userId) {
        return new PointsBalanceResponse(userId, currentBalance(userId));
    }

    public PageResponse<PointTransactionItem> transactions(String userId, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, pageSize), MAX_LEDGER_PAGE_SIZE);
        Page<PointTransaction> result = transactionMapper.selectPage(
                new Page<>(safePage, safeSize),
                new QueryWrapper<PointTransaction>()
                        .eq("user_id", userId)
                        .orderByDesc("created_at")
                        .orderByDesc("id"));
        List<PointTransactionItem> items = result.getRecords().stream()
                .map(PointsService::toItem)
                .toList();
        return new PageResponse<>(items, result.getTotal(), safePage, safeSize);
    }

    // ---------- user actions ----------

    public CheckinResponse checkin(String userId) {
        if (!rateLimitService.tryAcquire("checkin", userId, CHECKIN_RATE_LIMIT_PER_MINUTE,
                Duration.ofMinutes(1))) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "too_many_requests",
                    "请求太频繁，请稍后再试。");
        }
        requireUser(userId);
        long reward = settingLong("points.checkinReward", 5);
        if (reward <= 0) {
            return new CheckinResponse(false, 0, currentBalance(userId));
        }
        String today = LocalDate.now(CHECKIN_ZONE).format(CHECKIN_DAY);

        // Base reward; the unique day key makes concurrent replays safe (6.2).
        String baseKey = "checkin:%s:%s:base".formatted(userId, today);
        PointTransaction existing = transactionMapper.findByIdemKey(SCOPE_PLATFORM, baseKey);
        if (existing != null) {
            return new CheckinResponse(false, 0, currentBalance(userId));
        }
        PointTransaction base = applyOrReplay(userId, reward, "EARN", "CHECKIN",
                SCOPE_PLATFORM, baseKey, null, null, null, null);

        // VIP extra bonus as a separate transaction; eligibility per the VIP
        // state when this check-in transaction began (design 6.2).
        long bonus = vipService.checkinBonusFor(userId);
        if (bonus > 0) {
            String vipKey = "checkin:%s:%s:vip".formatted(userId, today);
            if (transactionMapper.findByIdemKey(SCOPE_PLATFORM, vipKey) == null) {
                applyOrReplay(userId, bonus, "EARN", "VIP_MULTIPLIER",
                        SCOPE_PLATFORM, vipKey, "VIP",
                        base.getId() == null ? null : String.valueOf(base.getId()),
                        "Shine 会员签到加成", null);
            }
        }
        return new CheckinResponse(true, reward + Math.max(bonus, 0), currentBalance(userId));
    }

    /** Called inside user registration; joins that transaction, replay-safe. */
    public void signupReward(String userId) {
        long reward = settingLong("points.signupReward", 5);
        if (reward <= 0) {
            return;
        }
        ledger.apply(userId, reward, "EARN", "SIGNUP", SCOPE_PLATFORM,
                "signup:" + userId, null, null, null, null);
    }

    /**
     * Card redemption credit (design 7.4): fixed face value, the VIP
     * multiplier is deliberately NOT applied to cards.
     */
    public PointsBalanceResponse creditCard(String userId, long cardId, long amount) {
        PointTransaction txn = applyOrReplay(userId, amount, "EARN", "CARD",
                SCOPE_PLATFORM, "card:" + cardId, "CARD", String.valueOf(cardId),
                "卡密兑换", null);
        return new PointsBalanceResponse(userId, txn.getBalanceAfter());
    }

    // ---------- internal API ----------

    public InternalPointsChangeResponse award(String appId, InternalPointsChangeRequest request) {
        requireUser(request.userId());
        // VIP multiplier applied server-side; meta records the audit trail
        // (original / multiplier / applied) for later review (design 6.2).
        double multiplier = vipService.pointsMultiplierFor(request.userId());
        long applied = Math.round(request.amount() * multiplier);
        String idempotencyKey = request.idempotencyKey();
        PointTransaction existing = transactionMapper.findByIdemKey(appId, idempotencyKey);
        if (existing != null) {
            return replayChange(existing, request.userId(), applied);
        }
        String meta = changeMeta(request.amount(), multiplier, applied);
        PointTransaction txn = applyOrReplay(request.userId(), applied, "EARN", "APP",
                appId, idempotencyKey, "APP", request.refId(), request.note(), meta);
        return new InternalPointsChangeResponse(txn.getId(), txn.getBalanceAfter(), false);
    }

    public InternalPointsChangeResponse spend(String appId, InternalPointsChangeRequest request) {
        requireUser(request.userId());
        enforceSpendLimits(appId, request.userId(), request.amount());
        String idempotencyKey = request.idempotencyKey();
        PointTransaction existing = transactionMapper.findByIdemKey(appId, idempotencyKey);
        if (existing != null) {
            return replayChange(existing, request.userId(), -request.amount());
        }
        PointTransaction txn = applyOrReplay(request.userId(), -request.amount(), "SPEND", "APP",
                appId, idempotencyKey, "APP", request.refId(), request.note(), null);
        return new InternalPointsChangeResponse(txn.getId(), txn.getBalanceAfter(), false);
    }

    public InternalPointsChangeResponse refund(String appId, InternalPointsRefundRequest request) {
        requireUser(request.userId());
        String idempotencyKey = "refund:%d:%s".formatted(request.originalTransactionId(),
                request.requestId());
        PointTransaction existing = transactionMapper.findByIdemKey(appId, idempotencyKey);
        if (existing != null) {
            return replayChange(existing, request.userId(), request.amount());
        }

        // Refund review happens on locked rows (design 6.2).
        PointsLedgerService.RefundState state =
                ledger.refundState(request.userId(), request.originalTransactionId());
        PointTransaction original = state.original();
        if (original == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "transaction_not_found",
                    "没有找到原扣减流水。");
        }
        if (!appId.equals(original.getAppId()) || !"SPEND".equals(original.getType())
                || !"APP".equals(original.getSource())
                || !request.userId().equals(original.getUserId())) {
            throw new ApiException(HttpStatus.CONFLICT, "refund_target_invalid",
                    "原流水不是该应用对该用户的扣减记录。");
        }
        long refunded = state.refunded();
        if (refunded + request.amount() > -original.getDelta()) {
            throw new ApiException(HttpStatus.CONFLICT, "refund_exceeds_original",
                    "累计退款超过原扣减额。");
        }

        PointTransaction txn = applyOrReplay(request.userId(), request.amount(), "REFUND", "APP",
                appId, idempotencyKey, "APP", String.valueOf(original.getId()),
                request.note(), null);
        return new InternalPointsChangeResponse(txn.getId(), txn.getBalanceAfter(), false);
    }

    // ---------- admin ----------

    public PointsBalanceResponse adminAdjust(String operatorId, String userId,
                                             AdminAdjustRequest request, String idempotencyKey) {
        requireUser(userId);
        if (request.amount() == 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_amount", "调整额不能为 0。");
        }
        String scopedKey = "adjust:%s:%s".formatted(operatorId, idempotencyKey);
        PointTransaction txn = applyOrReplay(userId, request.amount(), "ADJUST", "ADMIN",
                SCOPE_PLATFORM, scopedKey, "ADMIN", userId, request.reason(), null);
        return new PointsBalanceResponse(userId, txn.getBalanceAfter());
    }

    // ---------- helpers ----------

    private PointTransaction applyOrReplay(String userId, long delta, String type, String source,
                                           String appId, String idempotencyKey,
                                           String refType, String refId, String note, String meta) {
        try {
            return ledger.apply(userId, delta, type, source, appId, idempotencyKey,
                    refType, refId, note, meta);
        } catch (LedgerConflictException ex) {
            // A concurrent call committed the same key first; our transaction
            // (including the balance update) rolled back. Replay the winner.
            PointTransaction replay = transactionMapper.findByIdemKey(appId, idempotencyKey);
            if (replay == null) {
                throw new ApiException(HttpStatus.CONFLICT, "idempotency_conflict",
                        "幂等键冲突，请稍后重试。");
            }
            validateReplay(replay, userId, delta, type);
            return replay;
        }
    }

    private InternalPointsChangeResponse replayChange(PointTransaction existing, String userId,
                                                      long expectedDelta) {
        validateReplay(existing, userId, expectedDelta,
                expectedDelta > 0 ? "EARN" : "SPEND");
        return new InternalPointsChangeResponse(existing.getId(), existing.getBalanceAfter(), true);
    }

    private void validateReplay(PointTransaction existing, String userId, long expectedDelta,
                                String expectedType) {
        if (!userId.equals(existing.getUserId()) || existing.getDelta() != expectedDelta
                || !expectedType.equals(existing.getType())) {
            throw new ApiException(HttpStatus.CONFLICT, "idempotency_conflict",
                    "同一幂等键的参数与原流水不一致。");
        }
    }

    private void enforceSpendLimits(String appId, String userId, long amount) {
        App app = appMapper.selectById(appId);
        long perCall = appSettingLong(app, "spendLimitPerCall",
                settingLong("points.defaultSpendLimit", 1000));
        long perDay = appSettingLong(app, "spendLimitPerDay", 0);
        long perMinute = appSettingLong(app, "spendLimitPerMinute", 0);
        Instant now = Instant.now();

        if (perCall > 0 && amount > perCall) {
            throw spendLimit("单笔消费超过上限。");
        }
        if (perDay > 0 && transactionMapper.sumSpentSince(appId, userId,
                Timestamp.from(now.minus(Duration.ofDays(1)))) + amount > perDay) {
            throw spendLimit("当日消费超过上限。");
        }
        if (perMinute > 0 && transactionMapper.sumSpentSince(appId, userId,
                Timestamp.from(now.minus(Duration.ofMinutes(1)))) + amount > perMinute) {
            throw spendLimit("每分钟消费超过上限。");
        }
    }

    private static ApiException spendLimit(String message) {
        return new ApiException(HttpStatus.CONFLICT, "spend_limit_exceeded", message);
    }

    private long currentBalance(String userId) {
        PointAccount account = accountMapper.selectById(userId);
        return account == null ? 0 : account.getBalance();
    }

    private void requireUser(String userId) {
        if (userId == null || userMapper.selectById(userId) == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "user_not_found", "用户不存在。");
        }
    }

    private long settingLong(String key, long defaultValue) {
        Setting setting = settingMapper.selectById(key);
        if (setting == null || setting.value == null) {
            return defaultValue;
        }
        try {
            return new tools.jackson.databind.json.JsonMapper()
                    .readTree(setting.value).asLong(defaultValue);
        } catch (Exception ex) {
            return defaultValue;
        }
    }

    private long appSettingLong(App app, String field, long defaultValue) {
        if (app == null || app.settings == null || app.settings.isBlank()) {
            return defaultValue;
        }
        try {
            var points = new tools.jackson.databind.json.JsonMapper()
                    .readTree(app.settings).get("points");
            if (points == null || !points.has(field)) {
                return defaultValue;
            }
            return points.get(field).asLong(defaultValue);
        } catch (Exception ex) {
            return defaultValue;
        }
    }

    private static String changeMeta(long original, double multiplier, long applied) {
        return new tools.jackson.databind.json.JsonMapper()
                .createObjectNode()
                .put("original", original)
                .put("multiplier", multiplier)
                .put("applied", applied)
                .toString();
    }

    private static PointTransactionItem toItem(PointTransaction txn) {
        return new PointTransactionItem(txn.getId(), txn.getAppId(), txn.getDelta(),
                txn.getType(), txn.getSource(), txn.getRefType(), txn.getRefId(),
                txn.getNote(), txn.getBalanceAfter(), txn.getCreatedAt());
    }
}
