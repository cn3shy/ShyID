package com.shyid.app.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.shyid.app.dto.CreateMembershipRequest;
import com.shyid.app.dto.MembershipResponse;
import com.shyid.app.dto.UpdateMembershipRequest;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.mapper.AppMemberRoleMapper;
import com.shyid.app.mapper.AppMembershipMapper;
import com.shyid.app.mapper.UserConsentMapper;
import com.shyid.app.model.App;
import com.shyid.app.model.AppMemberRole;
import com.shyid.app.model.AppMembership;
import com.shyid.app.model.MembershipRow;
import com.shyid.common.audit.AuditService;
import com.shyid.common.error.ApiException;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class AdminMembershipService {

    private static final Set<String> ROLES = Set.of("USER", "DEVELOPER", "ADMIN", "OWNER");
    private static final List<String> ROLE_ORDER = List.of("OWNER", "ADMIN", "DEVELOPER", "USER");

    private final AppMembershipMapper membershipMapper;
    private final AppMemberRoleMapper roleMapper;
    private final AppMapper appMapper;
    private final UserMapper userMapper;
    private final UserConsentMapper consentMapper;
    private final AuditService auditService;

    public AdminMembershipService(AppMembershipMapper membershipMapper,
                                  AppMemberRoleMapper roleMapper,
                                  AppMapper appMapper,
                                  UserMapper userMapper,
                                  UserConsentMapper consentMapper,
                                  AuditService auditService) {
        this.membershipMapper = membershipMapper;
        this.roleMapper = roleMapper;
        this.appMapper = appMapper;
        this.userMapper = userMapper;
        this.consentMapper = consentMapper;
        this.auditService = auditService;
    }

    public List<MembershipResponse> listMembers(String appId) {
        requireApp(appId);
        Map<Long, List<String>> rolesById = roleMapper.selectList(null).stream()
                .filter(role -> role.getMembershipId() != null)
                .collect(Collectors.groupingBy(AppMemberRole::getMembershipId,
                        Collectors.mapping(AppMemberRole::getRole, Collectors.toList())));
        return membershipMapper.listWithUsers(appId).stream()
                .map(row -> toResponse(row, orderedRoles(rolesById.get(row.id))))
                .toList();
    }

    @Transactional
    public MembershipResponse addMember(String appId, CreateMembershipRequest request,
                                        String actorId, boolean actorIsShyIdOwner) {
        requireApp(appId);
        List<String> roles = normalizeRoles(request.roles());
        requireRolePermission(roles, actorIsShyIdOwner);
        User user = userMapper.selectById(request.userId().trim());
        if (user == null || "DELETED".equals(user.getStatus())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "user_not_found", "没有找到这个 Shy友");
        }
        AppMembership membership = new AppMembership();
        membership.setAppId(appId);
        membership.setUserId(user.getId());
        membership.setStatus("ACTIVE");
        membership.setGrantedBy(actorId);
        membership.setCreatedAt(Instant.now());
        membership.setUpdatedAt(Instant.now());
        try {
            membershipMapper.insert(membership);
        } catch (DuplicateKeyException ex) {
            throw new ApiException(HttpStatus.CONFLICT, "membership_exists",
                    "该用户已经是这个应用的成员");
        }
        insertRoles(membership.getId(), roles);
        auditService.record(actorId, "app.member_added", "APP_MEMBERSHIP",
                appId + ":" + user.getId(),
                new MemberAuditDetail(roles, membership.getStatus()), null);
        return new MembershipResponse(membership.getId(), appId, user.getId(),
                user.getUsername(), roles, membership.getStatus(), membership.getCreatedAt());
    }

    @Transactional
    public MembershipResponse updateMember(String appId, String userId,
                                           UpdateMembershipRequest request, String actorId,
                                           boolean actorIsShyIdOwner) {
        requireApp(appId);
        AppMembership membership = requireMembership(appId, userId);
        List<String> roles = request.roles() == null
                ? orderedRoles(roleMapper.findRoles(membership.getId()))
                : normalizeRoles(request.roles());
        if (request.roles() != null) {
            requireRolePermission(roles, actorIsShyIdOwner);
            roleMapper.deleteByMembershipId(membership.getId());
            insertRoles(membership.getId(), roles);
        }
        if (request.status() != null) {
            membership.setStatus(request.status());
        }
        membership.setUpdatedAt(Instant.now());
        membershipMapper.updateById(membership);
        if ("DISABLED".equals(membership.getStatus())) {
            consentMapper.deleteAuthorizations(userId, appId);
        }
        auditService.record(actorId, "app.member_updated", "APP_MEMBERSHIP",
                appId + ":" + userId,
                new MemberAuditDetail(roles, membership.getStatus()), null);
        return findResponse(appId, userId);
    }

    @Transactional
    public void removeMember(String appId, String userId, String actorId) {
        requireApp(appId);
        AppMembership membership = requireMembership(appId, userId);
        consentMapper.deleteAuthorizations(userId, appId);
        consentMapper.deleteConsents(userId, appId);
        membershipMapper.deleteById(membership.getId());
        auditService.record(actorId, "app.member_removed", "APP_MEMBERSHIP",
                appId + ":" + userId, null, null);
    }

    private MembershipResponse findResponse(String appId, String userId) {
        return membershipMapper.listWithUsers(appId).stream()
                .filter(row -> row.userId.equals(userId))
                .findFirst()
                .map(row -> toResponse(row, orderedRoles(roleMapper.findRoles(row.id))))
                .orElseThrow(() -> new IllegalStateException("Membership row vanished"));
    }

    private void insertRoles(Long membershipId, List<String> roles) {
        Instant now = Instant.now();
        for (String role : roles) {
            AppMemberRole memberRole = new AppMemberRole();
            memberRole.setMembershipId(membershipId);
            memberRole.setRole(role);
            memberRole.setCreatedAt(now);
            roleMapper.insert(memberRole);
        }
    }

    private MembershipRow listRow(String appId, String userId) {
        return membershipMapper.listWithUsers(appId).stream()
                .filter(row -> row.userId.equals(userId))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Membership row vanished"));
    }

    private MembershipResponse toResponse(MembershipRow row, List<String> roles) {
        return new MembershipResponse(row.id, row.appId, row.userId, row.username,
                roles, row.status, row.createdAt);
    }

    private List<String> normalizeRoles(List<String> requested) {
        if (requested == null || requested.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "roles_required", "请至少选择一个身份");
        }
        LinkedHashSet<String> selected = new LinkedHashSet<>();
        for (String role : requested) {
            String value = role == null ? "" : role.trim().toUpperCase();
            if (!ROLES.contains(value)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_role",
                        "身份只能是 USER、DEVELOPER、ADMIN 或 OWNER");
            }
            selected.add(value);
        }
        return orderedRoles(List.copyOf(selected));
    }

    private List<String> orderedRoles(List<String> roles) {
        Set<String> values = roles == null ? Set.of() : Set.copyOf(roles);
        return ROLE_ORDER.stream().filter(values::contains).toList();
    }

    private void requireRolePermission(List<String> roles, boolean actorIsShyIdOwner) {
        if (!actorIsShyIdOwner && roles.contains("OWNER")) {
            throw new ApiException(HttpStatus.FORBIDDEN, "forbidden",
                    "只有 ShyID Owner 可以授予应用 Owner 身份");
        }
    }

    private AppMembership requireMembership(String appId, String userId) {
        AppMembership membership = membershipMapper.selectOne(new QueryWrapper<AppMembership>()
                .eq("app_id", appId)
                .eq("user_id", userId));
        if (membership == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "membership_not_found",
                    "没有找到这条成员记录");
        }
        return membership;
    }

    private App requireApp(String appId) {
        App app = appMapper.selectById(appId);
        if (app == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "app_not_found", "没有找到这个应用");
        }
        return app;
    }

    private record MemberAuditDetail(List<String> roles, String status) {
    }
}
