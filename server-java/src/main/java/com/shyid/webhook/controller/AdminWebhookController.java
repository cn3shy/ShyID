package com.shyid.webhook.controller;

import com.shyid.webhook.model.AppWebhook;
import com.shyid.webhook.model.WebhookDelivery;
import com.shyid.webhook.service.WebhookService;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/apps/{appId}/webhooks")
public class AdminWebhookController {

    private final WebhookService webhookService;

    public AdminWebhookController(WebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @GetMapping
    public List<WebhookView> list(@PathVariable String appId) {
        return webhookService.listWebhooks(appId).stream()
                .map(webhook -> new WebhookView(webhook.getId(), webhook.getAppId(),
                        webhook.getUrl(), webhook.getEvents(), webhook.isEnabled(),
                        webhook.getCreatedAt().toString()))
                .toList();
    }

    @PostMapping
    public ResponseEntity<WebhookCreated> create(@PathVariable String appId,
                                                 @RequestBody CreateRequest request) {
        String secret = webhookService.createWebhook(appId, request.url(), request.events());
        return ResponseEntity.status(HttpStatus.CREATED)
                .header("Cache-Control", "no-store")
                .body(new WebhookCreated(secret));
    }

    @PatchMapping("/{webhookId}")
    public ResponseEntity<Void> toggle(@PathVariable String appId,
                                       @PathVariable long webhookId,
                                       @RequestBody ToggleRequest request) {
        webhookService.setEnabled(appId, webhookId, request.enabled());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{webhookId}")
    public ResponseEntity<Void> delete(@PathVariable String appId,
                                       @PathVariable long webhookId) {
        webhookService.deleteWebhook(appId, webhookId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{webhookId}/deliveries")
    public List<DeliveryView> deliveries(@PathVariable String appId,
                                         @PathVariable long webhookId) {
        return webhookService.listDeliveries(appId, webhookId).stream()
                .map(delivery -> new DeliveryView(delivery.getId(), delivery.getEventId(),
                        delivery.getEventType(), delivery.getStatus(), delivery.getAttempts(),
                        delivery.getLastError() == null ? null : delivery.getLastError(),
                        delivery.getCreatedAt().toString()))
                .toList();
    }

    public record CreateRequest(@NotEmpty List<String> events, String url) {
    }

    public record ToggleRequest(boolean enabled) {
    }

    public record WebhookCreated(String secret) {
    }

    public record WebhookView(long id, String appId, String url, String events,
                              boolean enabled, String createdAt) {
    }

    public record DeliveryView(long id, String eventId, String eventType, String status,
                               int attempts, String lastError, String createdAt) {
    }
}
