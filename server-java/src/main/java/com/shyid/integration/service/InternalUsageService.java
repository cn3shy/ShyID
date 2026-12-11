package com.shyid.integration.service;

import com.shyid.integration.dto.InternalUsageBatchRequest;
import com.shyid.integration.dto.InternalUsageEventRequest;
import com.shyid.integration.dto.InternalUsageEventResponse;
import com.shyid.integration.dto.InternalUsageSummaryItem;
import com.shyid.integration.dto.InternalUsageSummaryResponse;
import com.shyid.integration.model.InternalUsageSummaryRow;
import com.shyid.integration.mapper.InternalUsageMapper;
import com.shyid.integration.model.InternalUsageEvent;
import com.shyid.common.error.ApiException;
import com.shyid.user.mapper.UserMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Aggregate usage reporting (design 5.4). Idempotent per
 * (app_id, idempotency_key): replays return the original row untouched.
 * Only counters/units/non-sensitive dimensions are accepted.
 */
@Service
public class InternalUsageService {

    private final InternalUsageMapper usageMapper;
    private final UserMapper userMapper;
    private final InternalGuardService guard;
    private final ObjectMapper objectMapper;

    public InternalUsageService(InternalUsageMapper usageMapper,
                                UserMapper userMapper,
                                InternalGuardService guard,
                                ObjectMapper objectMapper) {
        this.usageMapper = usageMapper;
        this.userMapper = userMapper;
        this.guard = guard;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public InternalUsageEventResponse record(Jwt jwt, InternalUsageEventRequest request) {
        String appId = guard.requireAppId(jwt);
        return insert(appId, request);
    }

    @Transactional
    public List<InternalUsageEventResponse> recordBatch(Jwt jwt, InternalUsageBatchRequest request) {
        String appId = guard.requireAppId(jwt);
        List<InternalUsageEventResponse> results = new ArrayList<>();
        for (InternalUsageEventRequest event : request.events() == null
                ? List.<InternalUsageEventRequest>of() : request.events()) {
            results.add(insert(appId, event));
        }
        return results;
    }

    public InternalUsageSummaryResponse summarize(Jwt jwt, Instant from, Instant to,
                                                  String eventType) {
        String appId = guard.requireAppId(jwt);
        Instant effectiveTo = to == null ? Instant.now() : to;
        Instant effectiveFrom = from == null ? effectiveTo.minusSeconds(30L * 24 * 3600) : from;
        List<InternalUsageSummaryItem> items =
                usageMapper.summarize(appId, java.sql.Timestamp.from(effectiveFrom),
                                java.sql.Timestamp.from(effectiveTo), eventType)
                        .stream()
                        .map(row -> new InternalUsageSummaryItem(row.eventType, row.eventCount,
                                row.sumQuantity))
                        .toList();
        return new InternalUsageSummaryResponse(appId, effectiveFrom, effectiveTo, items);
    }

    private InternalUsageEventResponse insert(String appId, InternalUsageEventRequest request) {
        if (request.userId() == null || userMapper.selectById(request.userId()) == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "user_not_found", "用户不存在。");
        }
        long quantity = request.quantity() == null ? 1 : request.quantity();
        if (quantity < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_quantity", "数量不能为负。");
        }
        Instant occurredAt = request.occurredAt() == null ? Instant.now() : request.occurredAt();
        InternalUsageEvent event = new InternalUsageEvent();
        event.appId = appId;
        event.userId = request.userId();
        event.eventType = request.eventType();
        event.quantity = quantity;
        event.unit = request.unit();
        event.metadata = serializeMetadata(request.metadata());
        event.idempotencyKey = request.idempotencyKey();
        event.occurredAt = occurredAt;
        event.createdAt = Instant.now();
        try {
            usageMapper.insert(event);
            return new InternalUsageEventResponse(event.id, false);
        } catch (DuplicateKeyException ex) {
            InternalUsageEvent existing = usageMapper.findExisting(appId, request.idempotencyKey());
            return new InternalUsageEventResponse(existing == null ? null : existing.id, true);
        }
    }

    private String serializeMetadata(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(metadata);
        } catch (RuntimeException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_metadata",
                    "metadata 不是合法的结构化数据。");
        }
    }
}
