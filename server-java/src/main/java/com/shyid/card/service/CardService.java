package com.shyid.card.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shyid.card.mapper.CardBatchMapper;
import com.shyid.card.mapper.CardMapper;
import com.shyid.card.model.Card;
import com.shyid.card.model.CardBatch;
import com.shyid.common.audit.AuditService;
import com.shyid.common.error.ApiException;
import com.shyid.common.ratelimit.RateLimitService;
import com.shyid.common.web.PageResponse;
import com.shyid.points.service.PointsService;
import com.shyid.vip.mapper.VipPlanMapper;
import com.shyid.vip.model.VipPlan;
import com.shyid.vip.service.VipService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Card batches and redemption (design 7.4). Codes are UUIDv4 (~122 bit),
 * stored as SHA-256 of the normalized form; plaintext returns exactly once
 * in the batch-creation response (no-store). Redemption is atomic: the card
 * row is locked, status transitions happen once, and downstream credit is
 * idempotent (ledger key card:{id}).
 */
@Service
public class CardService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_BATCH_SIZE = 1000;
    private static final int REDEEM_RATE_LIMIT = 10;
    private static final Duration REDEEM_WINDOW = Duration.ofMinutes(5);

    private final CardBatchMapper batchMapper;
    private final CardMapper cardMapper;
    private final VipPlanMapper planMapper;
    private final PointsService pointsService;
    private final VipService vipService;
    private final RateLimitService rateLimitService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public CardService(CardBatchMapper batchMapper,
                       CardMapper cardMapper,
                       VipPlanMapper planMapper,
                       PointsService pointsService,
                       VipService vipService,
                       RateLimitService rateLimitService,
                       AuditService auditService) {
        this.batchMapper = batchMapper;
        this.cardMapper = cardMapper;
        this.planMapper = planMapper;
        this.pointsService = pointsService;
        this.vipService = vipService;
        this.rateLimitService = rateLimitService;
        this.auditService = auditService;
    }

    // ---------- admin ----------

    @Transactional
    public BatchResponse createBatch(String actorId, String type, Long pointsAmount,
                                     String planId, Integer durationDays, int quantity,
                                     Instant expiresAt, String note, String idempotencyKey) {
        if (!"POINTS".equals(type) && !"VIP".equals(type)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "card_type_invalid", "卡类型不合法。");
        }
        if (quantity < 1 || quantity > MAX_BATCH_SIZE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "quantity_invalid",
                    "单批数量为 1–1000。");
        }
        VipPlan plan = null;
        if ("POINTS".equals(type)) {
            if (pointsAmount == null || pointsAmount <= 0 || pointsAmount > 1_000_000) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "points_amount_invalid",
                        "光点面额不合法。");
            }
        } else {
            plan = planMapper.selectById(planId);
            if (plan == null || !plan.isActive()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "plan_invalid",
                        "VIP 卡需要有效套餐。");
            }
        }
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            // Request-level idempotency: retries never mint duplicate batches.
            CardBatch replay = batchMapper.selectOne(new QueryWrapper<CardBatch>()
                    .eq("note", "idem:" + idempotencyKey.trim()));
            if (replay != null) {
                return toResponse(replay, cardMapper);
            }
        }

        Instant now = Instant.now();
        CardBatch batch = new CardBatch();
        batch.setBatchNo("CB" + now.toString().replaceAll("\\D", "").substring(0, 14)
                + UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT));
        batch.setType(type);
        batch.setPointsAmount(pointsAmount);
        batch.setPlanId(planId);
        batch.setDurationDays(durationDays);
        batch.setQuantity(quantity);
        batch.setExpiresAt(expiresAt);
        batch.setNote(note != null && !note.isBlank() ? note
                : (idempotencyKey == null || idempotencyKey.isBlank()
                        ? null : "idem:" + idempotencyKey.trim()));
        batch.setCreatedBy(actorId);
        batch.setCreatedAt(now);
        batchMapper.insert(batch);

        List<String> codes = new ArrayList<>(quantity);
        for (int i = 0; i < quantity; i++) {
            String code = UUID.randomUUID().toString();
            codes.add(code);
            Card card = new Card();
            card.setBatchId(batch.getId());
            card.setCodeHash(com.shyid.common.crypto.HashUtil.sha256Hex(normalize(code)));
            card.setCodePrefix(code.substring(0, 8));
            card.setType(type);
            card.setPointsAmount(pointsAmount);
            card.setPlanId(planId);
            card.setDurationDays(durationDays);
            card.setStatus("ACTIVE");
            card.setExpiresAt(expiresAt);
            card.setCreatedAt(now);
            card.setUpdatedAt(now);
            try {
                cardMapper.insert(card);
            } catch (DuplicateKeyException ex) {
                throw new IllegalStateException("card code hash collision", ex);
            }
        }
        auditService.record(actorId, "card.batch_created", "CARD_BATCH",
                String.valueOf(batch.getId()),
                Map.of("type", type, "quantity", quantity,
                        "planId", planId == null ? "" : planId), null);
        BatchResponse response = toResponse(batch, cardMapper);
        response.codes = codes;
        return response;
    }

    public List<BatchResponse> listBatches() {
        return batchMapper.selectList(new QueryWrapper<CardBatch>()
                        .orderByDesc("created_at")).stream()
                .map(batch -> toResponse(batch, cardMapper))
                .toList();
    }

    public PageResponse<Card> listCards(Long batchId, String status, String type,
                                        String redeemedBy, int page, int pageSize) {
        QueryWrapper<Card> query = new QueryWrapper<Card>()
                .orderByDesc("created_at").orderByDesc("id");
        if (batchId != null) {
            query.eq("batch_id", batchId);
        }
        if (status != null && !status.isBlank()) {
            query.eq("status", status.trim());
        }
        if (type != null && !type.isBlank()) {
            query.eq("type", type.trim());
        }
        if (redeemedBy != null && !redeemedBy.isBlank()) {
            query.eq("redeemed_by", redeemedBy.trim());
        }
        Page<Card> result = cardMapper.selectPage(
                new Page<>(Math.max(1, page), Math.min(Math.max(1, pageSize), 200)), query);
        return new PageResponse<>(result.getRecords(), result.getTotal(),
                (int) result.getCurrent(), (int) result.getSize());
    }

    @Transactional
    public void disableCard(String actorId, long cardId) {
        Card card = cardMapper.lockById(cardId);
        if (card == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "card_not_found", "没有找到这张卡密");
        }
        if (!"ACTIVE".equals(card.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "card_not_active", "只有未使用的卡可以作废。");
        }
        card.setStatus("DISABLED");
        card.setUpdatedAt(Instant.now());
        cardMapper.updateById(card);
        auditService.record(actorId, "card.disabled", "CARD", String.valueOf(cardId), null, null);
    }

    @Transactional
    public int disableBatch(String actorId, long batchId) {
        CardBatch batch = batchMapper.selectById(batchId);
        if (batch == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "batch_not_found", "没有找到这个批次");
        }
        List<Card> active = cardMapper.selectList(new QueryWrapper<Card>()
                .eq("batch_id", batchId).eq("status", "ACTIVE"));
        Instant now = Instant.now();
        for (Card card : active) {
            card.setStatus("DISABLED");
            card.setUpdatedAt(now);
            cardMapper.updateById(card);
        }
        auditService.record(actorId, "card.batch_disabled", "CARD_BATCH",
                String.valueOf(batchId), Map.of("disabled", active.size()), null);
        return active.size();
    }

    // ---------- redemption ----------

    public List<Card> myCards(String userId) {
        return cardMapper.selectList(new QueryWrapper<Card>()
                .eq("redeemed_by", userId).orderByDesc("redeemed_at"));
    }

    @Transactional
    public RedeemResult redeem(String userId, String rawCode, String ipHash) {
        if (!rateLimitService.tryAcquire("card-redeem", userId + "\n" + ipHash,
                REDEEM_RATE_LIMIT, REDEEM_WINDOW)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "too_many_requests",
                    "兑换太频繁，请稍后再试。");
        }
        String codeHash = com.shyid.common.crypto.HashUtil.sha256Hex(normalize(rawCode));
        Card card = cardMapper.findByCodeHash(codeHash);
        Instant now = Instant.now();
        if (card == null) {
            auditService.record(userId, "card.redeem_failed", "CARD", null,
                    Map.of("reason", "not_found"), ipHash);
            throw cardInvalid();
        }
        Card locked = cardMapper.lockById(card.getId());
        if ("REDEEMED".equals(locked.getStatus())) {
            if (userId.equals(locked.getRedeemedBy())) {
                // Same user retrying the same code → original result, no double credit.
                return resultOf(locked);
            }
            auditService.record(userId, "card.redeem_failed", "CARD",
                    String.valueOf(locked.getId()), Map.of("reason", "already_redeemed"), ipHash);
            throw new ApiException(HttpStatus.CONFLICT, "card_already_redeemed",
                    "这张卡已被兑换。");
        }
        if (!"ACTIVE".equals(locked.getStatus())
                || (locked.getExpiresAt() != null && locked.getExpiresAt().isBefore(now))) {
            if ("ACTIVE".equals(locked.getStatus())) {
                locked.setStatus("EXPIRED");
                locked.setUpdatedAt(now);
                cardMapper.updateById(locked);
            }
            auditService.record(userId, "card.redeem_failed", "CARD",
                    String.valueOf(locked.getId()), Map.of("reason", locked.getStatus()), ipHash);
            throw cardInvalid();
        }

        locked.setStatus("REDEEMED");
        locked.setRedeemedBy(userId);
        locked.setRedeemedAt(now);
        locked.setUpdatedAt(now);
        locked.setRedeemRef(String.valueOf(locked.getId()));
        cardMapper.updateById(locked);

        RedeemResult result;
        if ("POINTS".equals(locked.getType())) {
            var balance = pointsService.creditCard(userId, locked.getId(), locked.getPointsAmount());
            result = new RedeemResult("POINTS", locked.getPointsAmount(), null, balance.balance());
        } else {
            VipPlan plan = planMapper.selectById(locked.getPlanId());
            if (plan == null) {
                throw new ApiException(HttpStatus.CONFLICT, "card_invalid", "卡密无效。");
            }
            var subscription = vipService.redeemCard(userId, plan, locked.getDurationDays());
            result = new RedeemResult("VIP", null, subscription.planName(), null);
        }
        auditService.record(userId, "card.redeemed", "CARD", String.valueOf(locked.getId()),
                Map.of("type", locked.getType()), ipHash);
        return result;
    }

    private static ApiException cardInvalid() {
        // Uniform failure: never reveal whether a code exists (design 7.4).
        return new ApiException(HttpStatus.CONFLICT, "card_invalid", "卡密无效。");
    }

    private RedeemResult resultOf(Card locked) {
        if ("POINTS".equals(locked.getType())) {
            return new RedeemResult("POINTS", locked.getPointsAmount(), null, null);
        }
        VipPlan plan = locked.getPlanId() == null ? null : planMapper.selectById(locked.getPlanId());
        return new RedeemResult("VIP", null, plan == null ? locked.getPlanId() : plan.getName(),
                null);
    }

    private static String normalize(String code) {
        return code == null ? "" : code.trim().replace("-", "").replace(" ", "").toLowerCase(Locale.ROOT);
    }

    private static BatchResponse toResponse(CardBatch batch, CardMapper cardMapper) {
        BatchResponse response = new BatchResponse();
        response.id = batch.getId();
        response.batchNo = batch.getBatchNo();
        response.type = batch.getType();
        response.pointsAmount = batch.getPointsAmount();
        response.planId = batch.getPlanId();
        response.durationDays = batch.getDurationDays();
        response.quantity = batch.getQuantity();
        response.expiresAt = batch.getExpiresAt();
        response.note = batch.getNote();
        response.createdAt = batch.getCreatedAt().toString();
        response.active = countOf(cardMapper, batch.getId(), "ACTIVE");
        response.redeemed = countOf(cardMapper, batch.getId(), "REDEEMED");
        response.disabled = countOf(cardMapper, batch.getId(), "DISABLED");
        response.expired = countOf(cardMapper, batch.getId(), "EXPIRED");
        return response;
    }

    private static long countOf(CardMapper cardMapper, long batchId, String status) {
        return cardMapper.selectCount(new QueryWrapper<Card>()
                .eq("batch_id", batchId).eq("status", status));
    }

    public record RedeemResult(String type, Long pointsAwarded, String planName, Long balance) {
    }

    public static class BatchResponse {
        public Long id;
        public String batchNo;
        public String type;
        public Long pointsAmount;
        public String planId;
        public Integer durationDays;
        public int quantity;
        public Instant expiresAt;
        public String note;
        public String createdAt;
        public long active;
        public long redeemed;
        public long disabled;
        public long expired;
        public List<String> codes;
    }
}
