package com.shyid.admin.controller;

import com.shyid.admin.dto.CreateInviteRequest;
import com.shyid.admin.dto.InviteResponse;
import com.shyid.admin.service.AdminInviteService;
import com.shyid.user.dto.CreatedInvite;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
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
@RequestMapping("/api/v1/admin/invites")
public class AdminInviteController {

    private final AdminInviteService adminInviteService;

    public AdminInviteController(AdminInviteService adminInviteService) {
        this.adminInviteService = adminInviteService;
    }

    @GetMapping
    public List<InviteResponse> list() {
        return adminInviteService.list();
    }

    @PostMapping
    public ResponseEntity<CreatedInvite> create(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @Valid @RequestBody CreateInviteRequest request) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(adminInviteService.create(request, principal.getUsername()));
    }

    @PatchMapping("/{codeHash}")
    public InviteResponse setDisabled(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String codeHash,
            @RequestBody InviteToggleRequest request) {
        return adminInviteService.setDisabled(codeHash, request.disabled(), principal.getUsername());
    }

    @DeleteMapping("/{codeHash}")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String codeHash) {
        adminInviteService.delete(codeHash, principal.getUsername());
        return ResponseEntity.noContent().build();
    }

    public record InviteToggleRequest(boolean disabled) {
    }
}
