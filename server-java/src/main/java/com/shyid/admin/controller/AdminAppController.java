package com.shyid.admin.controller;

import com.shyid.app.dto.AppResponse;
import com.shyid.app.dto.ClientResponse;
import com.shyid.app.dto.CreateAppRequest;
import com.shyid.app.dto.CreateClientRequest;
import com.shyid.app.dto.UpdateAppRequest;
import com.shyid.app.service.AdminAppService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/apps")
public class AdminAppController {

    private final AdminAppService adminAppService;

    public AdminAppController(AdminAppService adminAppService) {
        this.adminAppService = adminAppService;
    }

    @GetMapping
    public List<AppResponse> list() {
        return adminAppService.listApps();
    }

    @PostMapping
    public ResponseEntity<AppResponse> create(@AuthenticationPrincipal
                                              org.springframework.security.core.userdetails.User principal,
                                              @Valid @RequestBody CreateAppRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(adminAppService.createApp(request, principal.getUsername()));
    }

    @PatchMapping("/{appId}")
    public AppResponse update(@AuthenticationPrincipal
                              org.springframework.security.core.userdetails.User principal,
                              @PathVariable String appId,
                              @Valid @RequestBody UpdateAppRequest request) {
        return adminAppService.updateApp(appId, request, principal.getUsername());
    }

    @GetMapping("/{appId}/clients")
    public List<ClientResponse> clients(@PathVariable String appId) {
        return adminAppService.listClients(appId);
    }

    @PostMapping("/{appId}/clients")
    public ResponseEntity<ClientResponse> createClient(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String appId,
            @Valid @RequestBody CreateClientRequest request) {
        ClientResponse response = adminAppService.createClient(appId, request, principal.getUsername());
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(response);
    }

    @PatchMapping("/{appId}/clients/{clientId}")
    public ClientResponse setClientEnabled(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String appId,
            @PathVariable String clientId,
            @RequestBody ClientToggleRequest request) {
        return adminAppService.setClientEnabled(appId, clientId, request.enabled(),
                principal.getUsername());
    }

    public record ClientToggleRequest(boolean enabled) {
    }
}
