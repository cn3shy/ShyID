package com.shyid.admin.controller;

import com.shyid.app.dto.AppResponse;
import com.shyid.app.dto.ClientResponse;
import com.shyid.app.dto.CreateAppRequest;
import com.shyid.app.dto.CreateClientRequest;
import com.shyid.app.dto.CreateMembershipRequest;
import com.shyid.app.dto.MembershipResponse;
import com.shyid.app.dto.UpdateAppRequest;
import com.shyid.app.dto.UpdateMembershipRequest;
import com.shyid.app.service.AdminAppService;
import com.shyid.app.service.AdminMembershipService;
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
@RequestMapping("/api/v1/admin/apps")
public class AdminAppController {

    private final AdminAppService adminAppService;
    private final AdminMembershipService membershipService;

    public AdminAppController(AdminAppService adminAppService,
                              AdminMembershipService membershipService) {
        this.adminAppService = adminAppService;
        this.membershipService = membershipService;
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

    public record ApiAccessRequest(boolean allowUnauthorized) {
    }

    @PostMapping("/{appId}/api-access")
    public AppResponse setApiAccess(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String appId,
            @RequestBody ApiAccessRequest request) {
        return adminAppService.setUnauthorizedAccess(appId, request.allowUnauthorized(),
                principal.getUsername());
    }

    @GetMapping("/{appId}/members")
    public List<MembershipResponse> members(@PathVariable String appId) {
        return membershipService.listMembers(appId);
    }

    @PostMapping("/{appId}/members")
    public ResponseEntity<MembershipResponse> addMember(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String appId,
            @Valid @RequestBody CreateMembershipRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(membershipService.addMember(appId, request, principal.getUsername()));
    }

    @PatchMapping("/{appId}/members/{userId}")
    public MembershipResponse updateMember(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String appId,
            @PathVariable String userId,
            @Valid @RequestBody UpdateMembershipRequest request) {
        return membershipService.updateMember(appId, userId, request, principal.getUsername());
    }

    @DeleteMapping("/{appId}/members/{userId}")
    public ResponseEntity<Void> removeMember(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String appId,
            @PathVariable String userId) {
        membershipService.removeMember(appId, userId, principal.getUsername());
        return ResponseEntity.noContent().build();
    }
}
