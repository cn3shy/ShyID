package com.shyid.vip.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shyid.app.mapper.AppMembershipMapper;
import com.shyid.app.model.AppMembership;
import com.shyid.common.audit.AuditService;
import com.shyid.common.error.ApiException;
import com.shyid.common.web.PageResponse;
import com.shyid.user.mapper.UserMapper;
import com.shyid.vip.dto.AdminGrantRequest;
import com.shyid.vip.dto.AdminSubscriptionItem;
import com.shyid.vip.dto.EntitlementsResponse;
import com.shyid.vip.dto.InternalVipResponse;
import com.shyid.vip.dto.VipPlanRequest;
import com.shyid.vip.dto.VipPlanResponse;
import com.shyid.vip.dto.VipStatusResponse;
import com.shyid.vip.mapper.OutboxMapper;
import com.shyid.vip.mapper.VipPlanMapper;
import com.shyid.vip.mapper.VipSubscriptionMapper;
import com.shyid.vip.model.OutboxEvent;
import com.shyid.vip.model.VipPlan;
import com.shyid.vip.model.VipSubscription;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * VIP subscription lifecycle (S4, design 7.1 / 7.2). Only one ACTIVE
 * subscription per user — enforced by the generated-column unique key, with
 * the active row locked for grant/extend decisions. Plan app_entitlements
 * drive source=VIP membership rows; expiry and cancel revoke them. Business
 * changes append vip.changed events to the transactional outbox.
 */
@Service
public class VipService {

    private static final int MAX_SUBSCRIPTION_PAGE_SIZE = 200;

    private final VipPlanMapper planMapper;
    private final VipSubscriptionMapper subscriptionMapper;
    private final OutboxMapper outboxMapper;
    private final AppMembershipMapper membershipMapper;
    private final UserMapper userMapper;
    private final AuditService auditService;
    private final JsonMapper jsonMapper = new JsonMapper();

    public VipService(VipPlanMapper planMapper,
                      VipSubscriptionMapper subscriptionMapper,
                      OutboxMapper outboxMapper,
                      AppMembershipMapper membershipMapper,
                      UserMapper userMapper,
                      AuditService auditService) {
        this.planMapper = planMapper;
        this.subscriptionMapper = subscriptionMapper;
        this.outboxMapper = outboxMapper;
        this.membershipMapper = membershipMapper;
        this.userMapper = userMapper;
        this.auditService = auditService;
    }

    // ---------- plans ----------

    @Transactional
    public VipPlanResponse createPlan(String actorId, VipPlanRequest request) {
        String id = request.id() == null || request.id().isBlank()
                ? "plan-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8)
                : request.id().trim().toLowerCase(java.util.Locale.ROOT);
        if (planMapper.selectById(id) != null) {
            throw new ApiException(HttpStatus.CONFLICT, "plan_exists", "套餐编码已被使用");
        }
        Instant now = Instant.now();
        VipPlan plan = new VipPlan();
        plan.setId(id);
        applyPlanRequest(plan, request);
        plan.setActive(request.active() == null || request.active());
        plan.setCreatedAt(now);
        plan.setUpdatedAt(now);
        planMapper.insert(plan);
        auditService.record(actorId, "vip.plan_created", "VIP_PLAN", id,
                Map.of("name", plan.getName(), "level", plan.getLevel()), null);
        return toPlanResponse(plan);
    }

    public List<VipPlanResponse> listPlans() {
        return planMapper.selectList(new QueryWrapper<VipPlan>()
                        .orderByDesc("level").orderByAsc("sort")).stream()
                .map(VipService::toPlanResponse)
                .toList();
    }

    @Transactional
    public VipPlanResponse updatePlan(String actorId, String planId, VipPlanRequest request) {
        VipPlan plan = planMapper.selectById(planId);
        if (plan == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "plan_not_found", "没有找到这个套餐");
        }
        applyPlanRequest(plan, request);
        if (request.active() != null) {
            plan.setActive(request.active());
        }
        plan.setUpdatedAt(Instant.now());
        planMapper.updateById(plan);
        auditService.record(actorId, "vip.plan_updated", "VIP_PLAN", planId,
                Map.of("active", plan.isActive()), null);
        return toPlanResponse(plan);
    }

    private void applyPlanRequest(VipPlan plan, VipPlanRequest request) {
        plan.setName(request.name().trim());
        if (request.level() != null) {
            plan.setLevel(request.level());
        }
        if (request.description() != null) {
            plan.setDescription(request.description().trim());
        }
        if (request.durationDays() != null) {
            plan.setDurationDays(request.durationDays());
        }
        if (request.priceCents() != null) {
            plan.setPriceCents(request.priceCents());
        }
        plan.setCurrency(request.currency() == null ? "CNY" : request.currency());
        plan.setBenefits(request.benefits() == null ? "{}"
                : jsonMapper.valueToTree(request.benefits()).toString());
        plan.setAppEntitlements(request.appEntitlements() == null ? "{}"
                : jsonMapper.valueToTree(request.appEntitlements()).toString());
        if (request.sort() != null) {
            plan.setSort(request.sort());
        }
        // 停用的套餐只影响新授予/购买；已生效订阅照常到期（design 7.1）。
        if (plan.getDurationDays() <= 0 || plan.getLevel() < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "plan_invalid", "套餐参数不合法。");
        }
    }

    // ---------- subscriptions ----------

    @Transactional
    public AdminSubscriptionItem grant(String actorId, AdminGrantRequest request) {
        if (userMapper.selectById(request.userId()) == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "user_not_found", "用户不存在。");
        }
        VipPlan plan = planMapper.selectById(request.planId());
        if (plan == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "plan_not_found", "没有找到这个套餐");
        }
        long days = request.days() == null ? plan.getDurationDays() : request.days();
        Instant now = Instant.now();
        Instant expires = now.plusSeconds(days * 24L * 3600);

        VipSubscription active = subscriptionMapper.lockActiveByUser(request.userId());
        VipSubscription subscription;
        if (active == null) {
            subscription = newSubscription(request.userId(), plan.getId(), now, expires);
            subscriptionMapper.insert(subscription);
        } else if (active.getPlanId().equals(plan.getId())) {
            // Same plan ACTIVE → extend (design 7.3 默认规则).
            active.setExpiresAt(active.getExpiresAt().plusSeconds(days * 24L * 3600));
            active.setUpdatedAt(now);
            subscriptionMapper.updateById(active);
            subscription = active;
        } else {
            // Different plan → upgrade: end the old one, start the new one
            // (design 7.2 升级；管理员路径不折算).
            active.setStatus("CANCELLED");
            active.setUpdatedAt(now);
            subscriptionMapper.updateById(active);
            removeVipMembers(request.userId(), now);
            subscription = newSubscription(request.userId(), plan.getId(), now, expires);
            subscriptionMapper.insert(subscription);
        }

        syncVipMembers(request.userId(), plan, subscription.getExpiresAt(), now);
        publishVipChanged(request.userId(), subscription, now);
        auditService.record(actorId, "vip.granted", "VIP_SUBSCRIPTION",
                request.userId(), Map.of("planId", plan.getId(), "days", days), null);
        return toItem(subscription, plan);
    }

    public PageResponse<AdminSubscriptionItem> listSubscriptions(String userId, String status,
                                                                 int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, pageSize), MAX_SUBSCRIPTION_PAGE_SIZE);
        QueryWrapper<VipSubscription> query = new QueryWrapper<VipSubscription>()
                .orderByDesc("created_at").orderByDesc("id");
        if (userId != null && !userId.isBlank()) {
            query.eq("user_id", userId.trim());
        }
        if (status != null && !status.isBlank()) {
            query.eq("status", status.trim());
        }
        Page<VipSubscription> result = subscriptionMapper.selectPage(new Page<>(safePage, safeSize), query);
        List<AdminSubscriptionItem> items = result.getRecords().stream()
                .map(subscription -> toItem(subscription, planMapper.selectById(subscription.getPlanId())))
                .toList();
        return new PageResponse<>(items, result.getTotal(), safePage, safeSize);
    }

    @Transactional
    public AdminSubscriptionItem cancel(String actorId, long subscriptionId) {
        VipSubscription subscription = subscriptionMapper.selectById(subscriptionId);
        if (subscription == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "subscription_not_found", "没有找到这条订阅");
        }
        if (!"ACTIVE".equals(subscription.getStatus())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "subscription_not_active",
                    "只有生效中的订阅可以取消。");
        }
        Instant now = Instant.now();
        subscription.setStatus("CANCELLED");
        subscription.setUpdatedAt(now);
        subscriptionMapper.updateById(subscription);
        removeVipMembers(subscription.getUserId(), now);
        publishVipChanged(subscription.getUserId(), subscription, now);
        auditService.record(actorId, "vip.cancelled", "VIP_SUBSCRIPTION",
                subscription.getUserId(), Map.of("planId", subscription.getPlanId()), null);
        return toItem(subscription, planMapper.selectById(subscription.getPlanId()));
    }

    /** Expiry sweep: mark EXPIRED, revoke source=VIP member rows, publish event. */
    @Transactional
    public int expireDue(Instant now) {
        List<VipSubscription> due = subscriptionMapper.findDue(now);
        for (VipSubscription subscription : due) {
            subscription.setStatus("EXPIRED");
            subscription.setUpdatedAt(now);
            subscriptionMapper.updateById(subscription);
            removeVipMembers(subscription.getUserId(), now);
            publishVipChanged(subscription.getUserId(), subscription, now);
            auditService.record(null, "vip.expired", "VIP_SUBSCRIPTION",
                    subscription.getUserId(), Map.of("planId", subscription.getPlanId()), null);
        }
        return due.size();
    }

    // ---------- reads ----------

    public VipStatusResponse statusFor(String userId) {
        VipSubscription active = subscriptionMapper.findActiveByUser(userId);
        if (active == null) {
            return new VipStatusResponse(userId, false, null, null, 0, null, null, null);
        }
        VipPlan plan = planMapper.selectById(active.getPlanId());
        return new VipStatusResponse(userId, true, active.getPlanId(),
                plan == null ? active.getPlanId() : plan.getName(),
                plan == null ? 0 : plan.getLevel(), active.getStartedAt(), active.getExpiresAt(),
                plan == null ? "{}" : plan.getBenefits());
    }

    public EntitlementsResponse entitlementsFor(String userId) {
        VipStatusResponse status = statusFor(userId);
        List<EntitlementsResponse.AppEntitlement> apps = new ArrayList<>();
        if (status.active() && status.planId() != null) {
            VipPlan plan = planMapper.selectById(status.planId());
            if (plan != null && plan.getAppEntitlements() != null) {
                apps = parseAppEntitlements(plan.getAppEntitlements());
            }
        }
        return new EntitlementsResponse(status, apps);
    }

    public InternalVipResponse internalVip(String userId) {
        VipStatusResponse status = statusFor(userId);
        String appEntitlements = "{}";
        if (status.active() && status.planId() != null) {
            VipPlan plan = planMapper.selectById(status.planId());
            if (plan != null) {
                appEntitlements = plan.getAppEntitlements();
            }
        }
        return new InternalVipResponse(userId, status.active(), status.planId(),
                status.planName(), status.level(), status.expiresAt(), status.benefits(),
                appEntitlements);
    }

    /** VIP multiplier for internal award (design 6.2); S3 left this at 1. */
    public double pointsMultiplierFor(String userId) {
        VipSubscription active = subscriptionMapper.findActiveByUser(userId);
        if (active == null) {
            return 1.0;
        }
        VipPlan plan = planMapper.selectById(active.getPlanId());
        if (plan == null || plan.getBenefits() == null) {
            return 1.0;
        }
        return benefitsNumber(plan.getBenefits(), "pointsMultiplier", 1.0);
    }

    /** Extra daily check-in bonus for active VIP members (design 6.2). */
    public long checkinBonusFor(String userId) {
        VipSubscription active = subscriptionMapper.findActiveByUser(userId);
        if (active == null) {
            return 0;
        }
        VipPlan plan = planMapper.selectById(active.getPlanId());
        if (plan == null || plan.getBenefits() == null) {
            return 0;
        }
        return (long) benefitsNumber(plan.getBenefits(), "dailyCheckinBonus", 0);
    }

    public boolean isActiveVip(String userId) {
        return subscriptionMapper.findActiveByUser(userId) != null;
    }

    /**
     * VIP card redemption (design 7.4): none ACTIVE → create (source CARD);
     * same plan ACTIVE → extend; different plan ACTIVE → refuse with the
     * payment-rule conflict code.
     */
    @Transactional
    public AdminSubscriptionItem redeemCard(String userId, VipPlan plan, Integer durationDays) {
        long days = durationDays == null ? plan.getDurationDays() : durationDays;
        Instant now = Instant.now();
        VipSubscription active = subscriptionMapper.lockActiveByUser(userId);
        VipSubscription subscription;
        if (active == null) {
            subscription = newSubscription(userId, plan.getId(), now,
                    now.plusSeconds(days * 24L * 3600));
            subscription.setSource("CARD");
            subscriptionMapper.insert(subscription);
        } else if (active.getPlanId().equals(plan.getId())) {
            active.setExpiresAt(active.getExpiresAt().plusSeconds(days * 24L * 3600));
            active.setUpdatedAt(now);
            subscriptionMapper.updateById(active);
            subscription = active;
        } else {
            throw new ApiException(HttpStatus.CONFLICT, "active_subscription_conflict",
                    "当前已有其他 Shine 套餐，无法用会员卡兑换。");
        }
        syncVipMembers(userId, plan, subscription.getExpiresAt(), now);
        publishVipChanged(userId, subscription, now);
        auditService.record(userId, "vip.card_redeemed", "VIP_SUBSCRIPTION", userId,
                Map.of("planId", plan.getId(), "days", days), null);
        return toItem(subscription, plan);
    }

    // ---------- outbox relay ----------

    /**
     * Marks a batch of PENDING events PUBLISHED after handing them to the
     * webhook fan-out (S6). Publishing stays transactional with fan-out so a
     * crash cannot lose events; consumers dedupe on event_id.
     */
    @Transactional
    public int relayOutbox(com.shyid.webhook.service.WebhookService webhookService) {
        List<OutboxEvent> batch = outboxMapper.lockPendingBatch(100);
        int published = 0;
        for (OutboxEvent event : batch) {
            webhookService.fanOutAndPublish(event);
            published++;
        }
        return published;
    }

    // ---------- helpers ----------

    private VipSubscription newSubscription(String userId, String planId,
                                            Instant startedAt, Instant expiresAt) {
        VipSubscription subscription = new VipSubscription();
        subscription.setUserId(userId);
        subscription.setPlanId(planId);
        subscription.setStatus("ACTIVE");
        subscription.setSource("ADMIN");
        subscription.setStartedAt(startedAt);
        subscription.setExpiresAt(expiresAt);
        subscription.setCreatedAt(startedAt);
        subscription.setUpdatedAt(startedAt);
        return subscription;
    }

    /**
     * plan.app_entitlements: {"appId":{"role":"pro","quotas":{...}}} →
     * upsert one source=VIP membership per app with an explicit role.
     */
    private void syncVipMembers(String userId, VipPlan plan, Instant expiresAt, Instant now) {
        if (plan.getAppEntitlements() == null || plan.getAppEntitlements().isBlank()) {
            return;
        }
        for (EntitlementsResponse.AppEntitlement entitlement
                : parseAppEntitlements(plan.getAppEntitlements())) {
            AppMembership existing = membershipMapper.selectOne(new QueryWrapper<AppMembership>()
                    .eq("app_id", entitlement.appId())
                    .eq("user_id", userId)
                    .eq("source", "VIP"));
            if (existing == null) {
                AppMembership membership = new AppMembership();
                membership.setAppId(entitlement.appId());
                membership.setUserId(userId);
                membership.setRole(entitlement.role());
                membership.setStatus("ACTIVE");
                membership.setSource("VIP");
                membership.setExpiresAt(expiresAt);
                membership.setCreatedAt(now);
                membership.setUpdatedAt(now);
                membershipMapper.insert(membership);
            } else {
                existing.setRole(entitlement.role());
                existing.setStatus("ACTIVE");
                existing.setExpiresAt(expiresAt);
                existing.setUpdatedAt(now);
                membershipMapper.updateById(existing);
            }
        }
    }

    /** Removes all source=VIP rows of the user; MANUAL/DEFAULT rows untouched. */
    private void removeVipMembers(String userId, Instant now) {
        membershipMapper.delete(new QueryWrapper<AppMembership>()
                .eq("user_id", userId)
                .eq("source", "VIP"));
        auditService.record(null, "vip.members_revoked", "APP_MEMBERSHIP", userId, null, null);
    }

    private void publishVipChanged(String userId, VipSubscription subscription, Instant now) {
        String payload = jsonMapper.createObjectNode()
                .put("userId", userId)
                .put("planId", subscription.getPlanId())
                .put("status", subscription.getStatus())
                .put("source", subscription.getSource())
                .put("expiresAt", subscription.getExpiresAt().toString())
                .toString();
        outboxMapper.insert(OutboxEvent.pending("USER", userId, "vip.changed", payload, now));
    }

    private List<EntitlementsResponse.AppEntitlement> parseAppEntitlements(String json) {
        List<EntitlementsResponse.AppEntitlement> apps = new ArrayList<>();
        try {
            JsonNode root = jsonMapper.readTree(json);
            if (root == null || !root.isObject()) {
                return apps;
            }
            var entries = root.properties();
            for (var entry : entries) {
                JsonNode value = entry.getValue();
                String role = value.has("role") ? value.get("role").asText() : "member";
                String quotas = value.has("quotas") ? value.get("quotas").toString() : null;
                apps.add(new EntitlementsResponse.AppEntitlement(entry.getKey(), role, quotas));
            }
        } catch (Exception ignored) {
            // malformed plan JSON stays inert instead of failing reads
        }
        return apps;
    }

    private double benefitsNumber(String benefitsJson, String field, double defaultValue) {
        try {
            JsonNode benefits = jsonMapper.readTree(benefitsJson);
            return benefits == null || !benefits.has(field)
                    ? defaultValue : benefits.get(field).asDouble(defaultValue);
        } catch (Exception ex) {
            return defaultValue;
        }
    }

    private AdminSubscriptionItem toItem(VipSubscription subscription, VipPlan plan) {
        return new AdminSubscriptionItem(subscription.getId(), subscription.getUserId(),
                subscription.getPlanId(), plan == null ? subscription.getPlanId() : plan.getName(),
                subscription.getStatus(), subscription.getSource(), subscription.getStartedAt(),
                subscription.getExpiresAt(), subscription.getCreatedAt());
    }

    private static VipPlanResponse toPlanResponse(VipPlan plan) {
        return new VipPlanResponse(plan.getId(), plan.getName(), plan.getLevel(),
                plan.getDescription(), plan.getDurationDays(), plan.getPriceCents(),
                plan.getCurrency(), plan.getBenefits(), plan.getAppEntitlements(),
                plan.isActive(), plan.getSort(), plan.getCreatedAt());
    }
}
