package com.shyid.app.controller;

import com.shyid.app.dto.AppResponse;
import com.shyid.app.dto.AppJoinRequestResponse;
import com.shyid.app.dto.ClientResponse;
import com.shyid.app.dto.ClientDiagnosticsResponse;
import com.shyid.app.dto.ClientSecretResponse;
import com.shyid.app.dto.CreateAppRequest;
import com.shyid.app.dto.CreateClientRequest;
import com.shyid.app.dto.MembershipResponse;
import com.shyid.app.dto.ReviewJoinRequestRequest;
import com.shyid.app.dto.UpdateAppRequest;
import com.shyid.app.dto.UpdateClientRequest;
import com.shyid.app.dto.UpdateMembershipRequest;
import com.shyid.app.service.DeveloperAppService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
@RequestMapping("/api/v1/developer/apps")
public class DeveloperAppController {

    private final DeveloperAppService service;

    public DeveloperAppController(DeveloperAppService service) {
        this.service = service;
    }

    @GetMapping
    public List<AppResponse> list(@AuthenticationPrincipal
                                  org.springframework.security.core.userdetails.User principal) {
        return service.listApps(principal.getUsername());
    }

    @PostMapping
    public ResponseEntity<AppResponse> create(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @Valid @RequestBody CreateAppRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.createApp(request, principal.getUsername()));
    }

    @PatchMapping("/{appId}")
    public AppResponse update(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String appId,
            @Valid @RequestBody UpdateAppRequest request) {
        return service.updateApp(appId, request, principal.getUsername());
    }

    @GetMapping("/{appId}/clients")
    public List<ClientResponse> clients(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String appId) {
        return service.listClients(appId, principal.getUsername());
    }

    @PostMapping("/{appId}/clients")
    public ResponseEntity<ClientResponse> createClient(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String appId,
            @Valid @RequestBody CreateClientRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(service.createClient(appId, request, principal.getUsername()));
    }

    @PatchMapping("/{appId}/clients/{clientId}")
    public ClientResponse updateClient(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String appId,
            @PathVariable String clientId,
            @Valid @RequestBody UpdateClientRequest request) {
        return service.updateClient(appId, clientId, request, principal.getUsername());
    }

    @PostMapping("/{appId}/clients/{clientId}/secrets/rotate")
    public ResponseEntity<ClientSecretResponse> rotateSecret(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String appId,
            @PathVariable String clientId) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(service.rotateClientSecret(appId, clientId, principal.getUsername()));
    }

    @GetMapping("/{appId}/clients/{clientId}/diagnostics")
    public ClientDiagnosticsResponse diagnostics(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String appId,
            @PathVariable String clientId) {
        return service.diagnoseClient(appId, clientId, principal.getUsername());
    }

    @DeleteMapping("/{appId}/clients/{clientId}")
    public ResponseEntity<Void> archiveClient(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String appId,
            @PathVariable String clientId) {
        service.archiveClient(appId, clientId, principal.getUsername());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{appId}/members")
    public List<MembershipResponse> members(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String appId) {
        return service.listMembers(appId, principal.getUsername());
    }

    @PatchMapping("/{appId}/members/{userId}")
    public MembershipResponse updateMember(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String appId,
            @PathVariable String userId,
            @Valid @RequestBody UpdateMembershipRequest request) {
        return service.updateMember(appId, userId, request, principal.getUsername(), isOwner(principal));
    }

    @DeleteMapping("/{appId}/members/{userId}")
    public ResponseEntity<Void> removeMember(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String appId,
            @PathVariable String userId) {
        service.removeMember(appId, userId, principal.getUsername());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{appId}/join-requests")
    public List<AppJoinRequestResponse> joinRequests(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String appId) {
        return service.listJoinRequests(appId, principal.getUsername());
    }

    @PatchMapping("/{appId}/join-requests/{requestId}")
    public AppJoinRequestResponse reviewJoinRequest(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String appId,
            @PathVariable long requestId,
            @Valid @RequestBody ReviewJoinRequestRequest request) {
        return service.reviewJoinRequest(appId, requestId, request.decision(),
                principal.getUsername());
    }

    private boolean isOwner(org.springframework.security.core.userdetails.User principal) {
        return principal.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_OWNER".equals(authority.getAuthority()));
    }
}
