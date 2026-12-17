package com.shyid.app.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.shyid.app.dto.CreateMembershipRequest;
import com.shyid.app.dto.MembershipResponse;
import com.shyid.app.dto.UpdateMembershipRequest;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.mapper.AppMembershipMapper;
import com.shyid.app.mapper.UserConsentMapper;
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

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

@Service
public class AdminMembershipService {

    private final AppMembershipMapper membershipMapper;
    private final AppMapper appMapper;
    private final UserMapper userMapper;
    private final UserConsentMapper consentMapper;
    private final AuditService auditService;
    private final AppJoinRequestService joinRequestService;

    public AdminMembershipService(AppMembershipMapper membershipMapper,
                                  AppMapper appMapper,
                                  UserMapper userMapper,
                                  UserConsentMapper consentMapper,
                                  AuditService auditService,
                                  AppJoinRequestService joinRequestService) {
        this.membershipMapper = membershipMapper;
        this.appMapper = appMapper;
        this.userMapper = userMapper;
        this.consentMapper = consentMapper;
        this.auditService = auditService;
        this.joinRequestService = joinRequestService;
    }

    public List<MembershipResponse> listMembers(String appId) {
        requireApp(appId);
        return membershipMapper.listWithUsers(appId).stream()
                .map(row -> toResponse(row))
                .toList();
    }

    @Transactional
    public MembershipResponse addMember(String appId, CreateMembershipRequest request,
                                        String actorId, boolean actorIsShyIdOwner) {
        requireApp(appId);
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
        auditService.record(actorId, "app.member_added", "APP_MEMBERSHIP",
                appId + ":" + user.getId(),
                new MemberAuditDetail(membership.getStatus()), null);
        joinRequestService.resolveOnManualMembership(appId, user.getId(), actorId);
        return new MembershipResponse(membership.getId(), appId, user.getId(),
                user.getUsername(), membership.getStatus(), membership.getCreatedAt());
    }

    @Transactional
    public MembershipResponse updateMember(String appId, String userId,
                                           UpdateMembershipRequest request, String actorId,
                                           boolean actorIsShyIdOwner) {
        requireApp(appId);
        AppMembership membership = requireMembership(appId, userId);
        if (request.status() != null) {
            membership.setStatus(request.status());
        }
        membership.setUpdatedAt(Instant.now());
        membershipMapper.updateById(membership);
        if ("DISABLED".equals(membership.getStatus())) {
            consentMapper.revokeRefreshTokensForUserApp(
                    userId, appId, Timestamp.from(Instant.now()));
            consentMapper.deleteAuthorizations(userId, appId);
            joinRequestService.cancelForDisabledMembership(appId, userId, actorId);
        } else {
            joinRequestService.resolveOnManualMembership(appId, userId, actorId);
        }
        auditService.record(actorId, "app.member_updated", "APP_MEMBERSHIP",
                appId + ":" + userId,
                new MemberAuditDetail(membership.getStatus()), null);
        return findResponse(appId, userId);
    }

    @Transactional
    public void removeMember(String appId, String userId, String actorId) {
        requireApp(appId);
        AppMembership membership = requireMembership(appId, userId);
        consentMapper.revokeRefreshTokensForUserApp(
                userId, appId, Timestamp.from(Instant.now()));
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
                .map(row -> toResponse(row))
                .orElseThrow(() -> new IllegalStateException("Membership row vanished"));
    }

    private MembershipResponse toResponse(MembershipRow row) {
        return new MembershipResponse(row.id, row.appId, row.userId, row.username,
                row.status, row.createdAt);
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

    private record MemberAuditDetail(String status) {
    }
}
