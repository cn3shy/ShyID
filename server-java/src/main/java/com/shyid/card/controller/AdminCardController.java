package com.shyid.card.controller;

import com.shyid.common.web.PageResponse;
import com.shyid.card.model.Card;
import com.shyid.card.service.CardService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/cards")
public class AdminCardController {

    private final CardService cardService;

    public AdminCardController(CardService cardService) {
        this.cardService = cardService;
    }

    public record CreateBatchRequest(
            @NotBlank String type,
            @Min(1) @Max(1_000_000) Long pointsAmount,
            String planId,
            @Min(1) @Max(3650) Integer durationDays,
            @Min(1) @Max(1000) int quantity,
            String expiresAt,
            String note
    ) {
    }

    /** Plaintext codes return exactly once; responses are never cacheable. */
    @PostMapping("/batches")
    public ResponseEntity<CardService.BatchResponse> createBatch(
            @AuthenticationPrincipal User principal,
            @RequestHeader("Idempotency-Key") @NotBlank String idempotencyKey,
            @RequestBody CreateBatchRequest request) {
        Instant expiresAt = request.expiresAt() == null || request.expiresAt().isBlank()
                ? null : Instant.parse(request.expiresAt());
        CardService.BatchResponse batch = cardService.createBatch(principal.getUsername(),
                request.type(), request.pointsAmount(), request.planId(), request.durationDays(),
                request.quantity(), expiresAt, request.note(), idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED)
                .header("Cache-Control", "no-store")
                .body(batch);
    }

    @GetMapping("/batches")
    public List<CardService.BatchResponse> batches() {
        return cardService.listBatches();
    }

    @GetMapping("/batches/{batchId}/disable")
    public ResponseEntity<Void> disableBatch(@AuthenticationPrincipal User principal,
                                             @PathVariable long batchId) {
        cardService.disableBatch(principal.getUsername(), batchId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping
    public PageResponse<Card> cards(@RequestParam(required = false) Long batchId,
                                    @RequestParam(required = false) String status,
                                    @RequestParam(required = false) String type,
                                    @RequestParam(required = false) String redeemedBy,
                                    @RequestParam(defaultValue = "1") int page,
                                    @RequestParam(defaultValue = "20") int pageSize) {
        return cardService.listCards(batchId, status, type, redeemedBy, page, pageSize);
    }

    @PostMapping("/{cardId}/disable")
    public ResponseEntity<Void> disableCard(@AuthenticationPrincipal User principal,
                                            @PathVariable long cardId) {
        cardService.disableCard(principal.getUsername(), cardId);
        return ResponseEntity.noContent().build();
    }
}
