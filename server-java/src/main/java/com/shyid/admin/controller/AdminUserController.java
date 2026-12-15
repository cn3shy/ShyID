package com.shyid.admin.controller;

import com.shyid.admin.dto.ResetPasswordResponse;
import com.shyid.admin.dto.UpdateUserRequest;
import com.shyid.admin.dto.UserSummary;
import com.shyid.admin.service.AdminUserService;
import com.shyid.user.service.AvatarService;
import com.shyid.common.web.PageResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/admin/users")
public class AdminUserController {

    private final AdminUserService adminUserService;
    private final AvatarService avatarService;

    public AdminUserController(AdminUserService adminUserService, AvatarService avatarService) {
        this.adminUserService = adminUserService;
        this.avatarService = avatarService;
    }

    @GetMapping
    public PageResponse<UserSummary> list(
            @RequestParam(required = false) String query,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return adminUserService.list(query, page, pageSize);
    }

    @GetMapping("/{id}")
    public UserSummary get(@PathVariable String id) {
        return adminUserService.get(id);
    }

    @PatchMapping("/{id}")
    public UserSummary update(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String id,
            @Valid @RequestBody UpdateUserRequest request) {
        return adminUserService.update(id, request, principal.getUsername(), isOwner(principal));
    }

    @PostMapping("/{id}/avatar")
    public ResponseEntity<Void> uploadAvatar(
            @PathVariable String id,
            @RequestParam("file") MultipartFile file) {
        avatarService.update(id, file);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/reset-password")
    public ResponseEntity<ResetPasswordResponse> resetPassword(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal,
            @PathVariable String id) {
        ResetPasswordResponse response = adminUserService.resetPassword(
                id, principal.getUsername(), isOwner(principal));
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(response);
    }

    private boolean isOwner(org.springframework.security.core.userdetails.User principal) {
        return principal.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_OWNER".equals(authority.getAuthority()));
    }
}
