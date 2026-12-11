package com.shyid.integration.controller;

import com.shyid.integration.dto.InternalUsageBatchRequest;
import com.shyid.integration.dto.InternalUsageEventRequest;
import com.shyid.integration.dto.InternalUsageEventResponse;
import com.shyid.integration.dto.InternalUsageSummaryResponse;
import com.shyid.integration.service.InternalGuardService;
import com.shyid.integration.service.InternalUsageService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;

@RestController
@RequestMapping("/internal/v1")
public class InternalUsageController {

    private final InternalUsageService usageService;
    private final InternalGuardService guard;

    public InternalUsageController(InternalUsageService usageService, InternalGuardService guard) {
        this.usageService = usageService;
        this.guard = guard;
    }

    @PostMapping("/usage/events")
    public ResponseEntity<InternalUsageEventResponse> record(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody InternalUsageEventRequest request) {
        guard.requireClientId(jwt, "POST /internal/v1/usage/events");
        return ResponseEntity.ok(usageService.record(jwt, request));
    }

    @PostMapping("/usage/events/batch")
    public ResponseEntity<List<InternalUsageEventResponse>> recordBatch(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody InternalUsageBatchRequest request) {
        guard.requireClientId(jwt, "POST /internal/v1/usage/events/batch");
        return ResponseEntity.ok(usageService.recordBatch(jwt, request));
    }

    @GetMapping("/usage/summary")
    public InternalUsageSummaryResponse summary(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String eventType) {
        guard.requireClientId(jwt, "GET /internal/v1/usage/summary");
        return usageService.summarize(jwt, parseInstant(from), parseInstant(to), eventType);
    }

    private static Instant parseInstant(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException ex) {
            throw new com.shyid.common.error.ApiException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "invalid_time",
                    "时间参数需要 ISO-8601 格式。");
        }
    }
}
