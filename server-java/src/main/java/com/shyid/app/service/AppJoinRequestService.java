package com.shyid.app.service;

import com.shyid.app.dto.AppJoinRequestResponse;
import com.shyid.app.mapper.AppJoinRequestMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.mapper.AppMembershipMapper;
import com.shyid.app.model.App;
import com.shyid.app.model.AppJoinRequest;
import com.shyid.app.model.AppMembership;
import com.shyid.app.model.JoinRequestRow;
import com.shyid.common.audit.AuditService;
import com.shyid.common.error.ApiException;
import com.shyid.common.ratelimit.RateLimitService;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import com.shyid.user.model.UserStatus;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Service
public class AppJoinRequestService {

    private static final Duration REQUEST_WINDOW = Duration.ofHours(24);
    private static final int REQUEST_LIMIT = 3;
    private static final Duration REJECTION_COOLDOWN = Duration.ofHours(24);
    private static final int MAX_NOTE_LENGTH = 280;

    public enum JoinAccessKind {
        AVAILABLE,
        PENDING,
        COOLDOWN,
        DISABLED_MEMBER,
        OPEN_LOGIN,
        ALREADY_MEMBER
    }

    public record JoinState(JoinAccessKind kind, Instant retryAt) {
    }

    private final AppJoinRequestMapper requestMapper;
    private final AppMapper appMapper;
    private final AppMembershipMapper membershipMapper;
    private final UserMapper userMapper;
    private final RateLimitService rateLimitService;
    private final AuditService auditService;

    public AppJoinRequestService(AppJoinRequestMapper requestMapper,
                                 AppMapper appMapper,
                                 AppMembershipMapper membershipMapper,
                                 UserMapper userMapper,
                                 RateLimitService rateLimitService,
                                 AuditService auditService) {
        this.requestMapper = requestMapper;
        this.appMapper = appMapper;
        this.membershipMapper = membershipMapper;
        this.userMapper = userMapper;
        this.rateLimitService = rateLimitService;
        this.auditService = auditService;
    }

    public JoinState joinState(String appId, String userId) {
        App app = requireApp(appId);
        return joinState(app, userId, Instant.now());
    }

    @Transactional
    public AppJoinRequestResponse submit(String appId, String userId, String rawNote) {
        App app = requireApp(appId);
        requireActiveUser(userId);
        if (!"ACTIVE".equals(app.status)) {
            throw new ApiException(HttpStatus.CONFLICT, "app_disabled", "该应用已停用");
        }
        if (app.isOpenLogin()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "join_not_required",
                    "该应用已允许所有 ShyID 用户登录，无需申请");
        }

        Instant now = Instant.now();
        AppMembership membership = membershipMapper.findByAppAndUser(appId, userId);
        if (membership != null && "DISABLED".equals(membership.getStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "membership_disabled",
                    "该账号已被此应用禁用，请联系应用管理者重新启用");
        }
        if (membership != null) {
            throw new ApiException(HttpStatus.CONFLICT, "already_member",
                    "你已经是这个应用的成员");
        }

        AppJoinRequest existing = requestMapper.findByAppAndUser(appId, userId);
        if (existing != null && "PENDING".equals(existing.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "join_request_pending",
                    "申请正在等待审批，请勿重复提交");
        }
        if (existing != null && "REJECTED".equals(existing.getStatus())
                && existing.getReviewedAt() != null
                && existing.getReviewedAt().plus(REJECTION_COOLDOWN).isAfter(now)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "join_request_cooldown",
                    "申请未通过，请等待 24 小时后再试");
        }
        String note = normalizeNote(rawNote);
        if (!rateLimitService.tryAcquire("app.join_request", appId + ":" + userId,
                REQUEST_LIMIT, REQUEST_WINDOW)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "join_request_rate_limited",
                    "提交次数过多，请稍后再试");
        }

        AppJoinRequest request = existing == null ? new AppJoinRequest() : existing;
        request.setAppId(appId);
        request.setUserId(userId);
        request.setNote(note);
        request.setStatus("PENDING");
        request.setReviewedBy(null);
        request.setReviewedAt(null);
        request.setCreatedAt(now);
        request.setUpdatedAt(now);
        try {
            if (existing == null) {
                requestMapper.insert(request);
            } else {
                requestMapper.updateById(request);
            }
        } catch (DuplicateKeyException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "join_request_pending",
                    "申请正在等待审批，请勿重复提交");
        }
        auditService.record(userId, "app.join_requested", "APP_JOIN_REQUEST",
                String.valueOf(request.getId()),
                new JoinRequestAuditDetail(appId, userId, note != null), null);
        return requireRow(request.getId());
    }

    public List<AppJoinRequestResponse> listPending(String appId) {
        requireApp(appId);
        return requestMapper.listPendingByAppId(appId).stream()
                .map(AppJoinRequestService::toResponse)
                .toList();
    }

    @Transactional
    public AppJoinRequestResponse review(String appId, long requestId,
                                         String decision, String actorId) {
        App app = requireApp(appId);
        AppJoinRequest request = requestMapper.findByIdForUpdate(requestId);
        if (request == null || !appId.equals(request.getAppId())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "join_request_not_found",
                    "没有找到这条加入申请");
        }
        if (!"PENDING".equals(request.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "join_request_resolved",
                    "这条申请已经处理过了");
        }

        Instant now = Instant.now();
        String normalizedDecision = decision == null ? "" : decision.trim();
        if ("APPROVED".equals(normalizedDecision)) {
            requireActiveUser(request.getUserId());
            if (app.isOpenLogin()) {
                throw new ApiException(HttpStatus.CONFLICT, "join_not_required",
                        "应用已允许所有 ShyID 用户登录，无需再审批");
            }
            AppMembership membership = membershipMapper.findByAppAndUser(appId, request.getUserId());
            if (membership != null && "DISABLED".equals(membership.getStatus())) {
                throw new ApiException(HttpStatus.CONFLICT, "membership_disabled",
                        "该账号已被此应用禁用，不能通过申请覆盖禁用状态");
            }
            if (membership == null) {
                membership = new AppMembership();
                membership.setAppId(appId);
                membership.setUserId(request.getUserId());
                membership.setStatus("ACTIVE");
                membership.setGrantedBy(actorId);
                membership.setCreatedAt(now);
                membership.setUpdatedAt(now);
                membershipMapper.insert(membership);
            }
            resolveRequest(request, "APPROVED", actorId, now);
            auditService.record(actorId, "app.join_request_approved", "APP_JOIN_REQUEST",
                    String.valueOf(request.getId()),
                    new JoinRequestAuditDetail(appId, request.getUserId(), request.getNote() != null),
                    null);
        } else if ("REJECTED".equals(normalizedDecision)) {
            AppMembership membership = membershipMapper.findByAppAndUser(appId, request.getUserId());
            if (membership != null && "ACTIVE".equals(membership.getStatus())) {
                throw new ApiException(HttpStatus.CONFLICT, "already_member",
                        "该用户已经是应用成员，无需拒绝申请");
            }
            resolveRequest(request, "REJECTED", actorId, now);
            auditService.record(actorId, "app.join_request_rejected", "APP_JOIN_REQUEST",
                    String.valueOf(request.getId()),
                    new JoinRequestAuditDetail(appId, request.getUserId(), request.getNote() != null),
                    null);
        } else {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_join_decision",
                    "审批结果只能是 APPROVED 或 REJECTED");
        }
        return requireRow(requestId);
    }

    @Transactional
    public void cancelPendingForOpenLogin(String appId, String actorId) {
        for (JoinRequestRow row : requestMapper.listPendingByAppId(appId)) {
            AppJoinRequest request = requestMapper.selectById(row.id);
            if (request == null || !"PENDING".equals(request.getStatus())) {
                continue;
            }
            resolveRequest(request, "CANCELED", actorId, Instant.now());
            auditService.record(actorId, "app.join_request_canceled", "APP_JOIN_REQUEST",
                    String.valueOf(request.getId()),
                    new JoinRequestCancelAuditDetail(appId, request.getUserId(), "open_login"), null);
        }
    }

    @Transactional
    public void resolveOnManualMembership(String appId, String userId, String actorId) {
        AppJoinRequest request = requestMapper.findByAppAndUser(appId, userId);
        if (request == null || !"PENDING".equals(request.getStatus())) {
            return;
        }
        Instant now = Instant.now();
        resolveRequest(request, "APPROVED", actorId, now);
        auditService.record(actorId, "app.join_request_approved", "APP_JOIN_REQUEST",
                String.valueOf(request.getId()),
                new JoinRequestAuditDetail(appId, userId, false), null);
    }

    @Transactional
    public void cancelForDisabledMembership(String appId, String userId, String actorId) {
        AppJoinRequest request = requestMapper.findByAppAndUser(appId, userId);
        if (request == null || !"PENDING".equals(request.getStatus())) {
            return;
        }
        Instant now = Instant.now();
        resolveRequest(request, "CANCELED", actorId, now);
        auditService.record(actorId, "app.join_request_canceled", "APP_JOIN_REQUEST",
                String.valueOf(request.getId()),
                new JoinRequestCancelAuditDetail(appId, userId, "membership_disabled"), null);
    }

    private JoinState joinState(App app, String userId, Instant now) {
        AppMembership membership = membershipMapper.findByAppAndUser(app.id, userId);
        if (membership != null && "ACTIVE".equals(membership.getStatus())) {
            return new JoinState(JoinAccessKind.ALREADY_MEMBER, null);
        }
        if (membership != null && "DISABLED".equals(membership.getStatus())) {
            return new JoinState(JoinAccessKind.DISABLED_MEMBER, null);
        }
        if (app.isOpenLogin()) {
            return new JoinState(JoinAccessKind.OPEN_LOGIN, null);
        }
        AppJoinRequest request = requestMapper.findByAppAndUser(app.id, userId);
        if (request != null && "PENDING".equals(request.getStatus())) {
            return new JoinState(JoinAccessKind.PENDING, null);
        }
        if (request != null && "REJECTED".equals(request.getStatus())
                && request.getReviewedAt() != null) {
            Instant retryAt = request.getReviewedAt().plus(REJECTION_COOLDOWN);
            if (retryAt.isAfter(now)) {
                return new JoinState(JoinAccessKind.COOLDOWN, retryAt);
            }
        }
        return new JoinState(JoinAccessKind.AVAILABLE, null);
    }

    private void resolveRequest(AppJoinRequest request, String status,
                                String actorId, Instant now) {
        request.setStatus(status);
        request.setReviewedBy(actorId);
        request.setReviewedAt(now);
        request.setUpdatedAt(now);
        requestMapper.updateById(request);
    }

    private AppJoinRequestResponse requireRow(long requestId) {
        JoinRequestRow row = requestMapper.findRowById(requestId);
        if (row == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "join_request_not_found",
                    "没有找到这条加入申请");
        }
        return toResponse(row);
    }

    private static AppJoinRequestResponse toResponse(JoinRequestRow row) {
        return new AppJoinRequestResponse(row.id, row.appId, row.userId, row.username,
                row.displayName, row.avatarUrl, row.note, row.status,
                row.createdAt, row.reviewedAt);
    }

    private App requireApp(String appId) {
        App app = appMapper.selectById(appId);
        if (app == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "app_not_found", "没有找到这个应用");
        }
        return app;
    }

    private void requireActiveUser(String userId) {
        User user = userMapper.selectById(userId);
        if (user == null || !UserStatus.ACTIVE.name().equals(user.getStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "user_inactive",
                    "当前 ShyID 账号状态不可用于此操作");
        }
    }

    private String normalizeNote(String rawNote) {
        if (rawNote == null) {
            return null;
        }
        String note = rawNote.trim();
        if (note.length() > MAX_NOTE_LENGTH) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "join_note_too_long",
                    "申请说明不能超过 280 字");
        }
        return note.isEmpty() ? null : note;
    }

    private record JoinRequestAuditDetail(String appId, String userId, boolean hasNote) {
    }

    private record JoinRequestCancelAuditDetail(String appId, String userId, String reason) {
    }
}
