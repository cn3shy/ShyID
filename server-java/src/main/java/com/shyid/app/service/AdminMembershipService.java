package com.shyid.app.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.shyid.app.dto.CreateMembershipRequest;
import com.shyid.app.dto.MembershipResponse;
import com.shyid.app.dto.UpdateMembershipRequest;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.mapper.AppMembershipMapper;
import com.shyid.app.model.App;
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
import java.util.List;

/**
 * Admin management of MANUAL app memberships. VIP-source rows belong to later
 * slices; this service never touches them.
 */
@Service
public class AdminMembershipService {

    private final AppMembershipMapper membershipMapper;
    private final AppMapper appMapper;
    private final UserMapper userMapper;
    private final AuditService auditService;
    private final com.shyid.vip.mapper.OutboxMapper outboxMapper;

    public AdminMembershipService(AppMembershipMapper membershipMapper,
                                  AppMapper appMapper,
                                  UserMapper userMapper,
                                  AuditService auditService,
                                  com.shyid.vip.mapper.OutboxMapper outboxMapper) {
        this.membershipMapper = membershipMapper;
        this.appMapper = appMapper;
        this.userMapper = userMapper;
        this.auditService = auditService;
        this.outboxMapper = outboxMapper;
    }

    private void publishMembershipChanged(String userId, String appId, String action,
                                          Instant now) {
        outboxMapper.insert(com.shyid.vip.model.OutboxEvent.pending("APP", appId,
                "app_membership.changed",
                new tools.jackson.databind.json.JsonMapper().createObjectNode()
                        .put("userId", userId)
                        .put("appId", appId)
                        .put("action", action)
                        .toString(),
                now));
    }

    public List<MembershipResponse> listMembers(String appId) {
        requireApp(appId);
        return membershipMapper.listWithUsers(appId).stream()
                .map(AdminMembershipService::toResponse)
                .toList();
    }

    @Transactional
    public MembershipResponse addMember(String appId, CreateMembershipRequest request,
                                        String actorId) {
        requireApp(appId);
        User user = userMapper.selectById(request.userId().trim());
        if (user == null || "DELETED".equals(user.getStatus())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "user_not_found", "没有找到这个 Shy友");
        }
        AppMembership membership = new AppMembership();
        membership.setAppId(appId);
        membership.setUserId(user.getId());
        membership.setRole(request.role().trim());
        membership.setStatus("ACTIVE");
        membership.setSource("MANUAL");
        membership.setGrantedBy(actorId);
        membership.setCreatedAt(Instant.now());
        membership.setUpdatedAt(Instant.now());
        try {
            membershipMapper.insert(membership);
        } catch (DuplicateKeyException ex) {
            throw new ApiException(HttpStatus.CONFLICT, "membership_exists",
                    "该用户在这个 Shy港已有一条 MANUAL 成员记录");
        }
        auditService.record(actorId, "app.member_added", "APP_MEMBERSHIP",
                appId + ":" + user.getId(),
                new MemberAuditDetail(membership.getRole(), membership.getStatus()), null);
        publishMembershipChanged(user.getId(), appId, "added", Instant.now());
        return new MembershipResponse(membership.getId(), appId, user.getId(),
                user.getUsername(), user.getDisplayName(), user.getAvatarUrl(),
                membership.getRole(), membership.getStatus(), membership.getSource(),
                membership.getExpiresAt(), membership.getCreatedAt());
    }

    @Transactional
    public MembershipResponse updateMember(String appId, String userId,
                                           UpdateMembershipRequest request, String actorId) {
        requireApp(appId);
        AppMembership membership = requireManual(appId, userId);
        if (request.role() != null) {
            membership.setRole(request.role().trim());
        }
        if (request.status() != null) {
            membership.setStatus(request.status());
        }
        membership.setUpdatedAt(Instant.now());
        membershipMapper.updateById(membership);
        auditService.record(actorId, "app.member_updated", "APP_MEMBERSHIP",
                appId + ":" + userId,
                new MemberAuditDetail(membership.getRole(), membership.getStatus()), null);
        return membershipMapper.listWithUsers(appId).stream()
                .filter(row -> row.userId.equals(userId) && "MANUAL".equals(row.source))
                .findFirst()
                .map(AdminMembershipService::toResponse)
                .orElseThrow(() -> new IllegalStateException("Membership row vanished"));
    }

    @Transactional
    public void removeMember(String appId, String userId, String actorId) {
        requireApp(appId);
        AppMembership membership = requireManual(appId, userId);
        membershipMapper.deleteById(membership.getId());
        auditService.record(actorId, "app.member_removed", "APP_MEMBERSHIP",
                appId + ":" + userId, null, null);
        publishMembershipChanged(userId, appId, "removed", Instant.now());
    }

    private AppMembership requireManual(String appId, String userId) {
        AppMembership membership = membershipMapper.selectOne(new QueryWrapper<AppMembership>()
                .eq("app_id", appId)
                .eq("user_id", userId)
                .eq("source", "MANUAL"));
        if (membership == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "membership_not_found",
                    "没有找到这条成员记录");
        }
        return membership;
    }

    private App requireApp(String appId) {
        App app = appMapper.selectById(appId);
        if (app == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "app_not_found", "没有找到这个 Shy港");
        }
        return app;
    }

    private static MembershipResponse toResponse(MembershipRow row) {
        return new MembershipResponse(row.id, row.appId, row.userId, row.username,
                row.displayName, row.avatarUrl, row.role, row.status, row.source,
                row.expiresAt, row.createdAt);
    }

    private record MemberAuditDetail(String role, String status) {
    }
}
