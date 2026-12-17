package com.shyid.app;

import com.shyid.app.dto.AppJoinRequestResponse;
import com.shyid.app.mapper.AppJoinRequestMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.mapper.AppMembershipMapper;
import com.shyid.app.model.App;
import com.shyid.app.model.AppJoinRequest;
import com.shyid.app.model.AppMembership;
import com.shyid.app.model.JoinRequestRow;
import com.shyid.app.service.AppJoinRequestService;
import com.shyid.common.audit.AuditService;
import com.shyid.common.error.ApiException;
import com.shyid.common.ratelimit.RateLimitService;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AppJoinRequestServiceTest {

    private final AppJoinRequestMapper requestMapper = mock(AppJoinRequestMapper.class);
    private final AppMapper appMapper = mock(AppMapper.class);
    private final AppMembershipMapper membershipMapper = mock(AppMembershipMapper.class);
    private final UserMapper userMapper = mock(UserMapper.class);
    private final RateLimitService rateLimitService = mock(RateLimitService.class);
    private final AuditService auditService = mock(AuditService.class);
    private final AppJoinRequestService service = new AppJoinRequestService(
            requestMapper, appMapper, membershipMapper, userMapper,
            rateLimitService, auditService);

    @BeforeEach
    void setUp() {
        App app = app("demo", false);
        when(appMapper.selectById("demo")).thenReturn(app);
        User user = user("user-1", "ACTIVE");
        when(userMapper.selectById("user-1")).thenReturn(user);
        when(rateLimitService.tryAcquire(any(), any(), eq(3), eq(Duration.ofHours(24))))
                .thenReturn(true);
        doAnswer(invocation -> {
            AppJoinRequest request = invocation.getArgument(0);
            request.setId(42L);
            return 1;
        }).when(requestMapper).insert(any(AppJoinRequest.class));
    }

    @Test
    void submitsPendingRequestAndRecordsAudit() {
        when(requestMapper.findByAppAndUser("demo", "user-1")).thenReturn(null);
        when(requestMapper.findRowById(42L)).thenReturn(row("PENDING", null));

        AppJoinRequestResponse response = service.submit("demo", "user-1", " 需要使用  ");

        assertThat(response.status()).isEqualTo("PENDING");
        ArgumentCaptor<AppJoinRequest> captor = ArgumentCaptor.forClass(AppJoinRequest.class);
        verify(requestMapper).insert(captor.capture());
        assertThat(captor.getValue().getNote()).isEqualTo("需要使用");
        verify(auditService).record(eq("user-1"), eq("app.join_requested"),
                eq("APP_JOIN_REQUEST"), eq("42"), any(), eq(null));
    }

    @Test
    void rejectsDuplicatePendingRequestBeforeConsumingRateLimit() {
        AppJoinRequest pending = request("PENDING", null);
        when(requestMapper.findByAppAndUser("demo", "user-1")).thenReturn(pending);

        assertThatThrownBy(() -> service.submit("demo", "user-1", null))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("join_request_pending"));
        verify(rateLimitService, never()).tryAcquire(any(), any(), eq(3), any());
    }

    @Test
    void enforcesRejectionCooldown() {
        AppJoinRequest rejected = request("REJECTED", Instant.now().minus(Duration.ofHours(1)));
        when(requestMapper.findByAppAndUser("demo", "user-1")).thenReturn(rejected);

        assertThatThrownBy(() -> service.submit("demo", "user-1", null))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("join_request_cooldown"));
    }

    @Test
    void enforcesRequestRateLimit() {
        when(requestMapper.findByAppAndUser("demo", "user-1")).thenReturn(null);
        when(rateLimitService.tryAcquire(any(), any(), eq(3), eq(Duration.ofHours(24))))
                .thenReturn(false);

        assertThatThrownBy(() -> service.submit("demo", "user-1", null))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("join_request_rate_limited"));
        verify(requestMapper, never()).insert(any(AppJoinRequest.class));
    }

    @Test
    void disabledMemberCannotBypassBanWithApplication() {
        AppMembership membership = membership("DISABLED");
        when(membershipMapper.findByAppAndUser("demo", "user-1")).thenReturn(membership);

        assertThatThrownBy(() -> service.submit("demo", "user-1", null))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("membership_disabled"));
    }

    @Test
    void approvalCreatesActiveMembership() {
        AppJoinRequest pending = request("PENDING", null);
        pending.setId(42L);
        when(requestMapper.findByIdForUpdate(42L)).thenReturn(pending);
        when(membershipMapper.findByAppAndUser("demo", "user-1")).thenReturn(null);
        when(requestMapper.findRowById(42L)).thenReturn(row("APPROVED", Instant.now()));

        AppJoinRequestResponse response =
                service.review("demo", 42L, "APPROVED", "developer-1");

        assertThat(response.status()).isEqualTo("APPROVED");
        ArgumentCaptor<AppMembership> membershipCaptor =
                ArgumentCaptor.forClass(AppMembership.class);
        verify(membershipMapper).insert(membershipCaptor.capture());
        assertThat(membershipCaptor.getValue().getStatus()).isEqualTo("ACTIVE");
        assertThat(membershipCaptor.getValue().getGrantedBy()).isEqualTo("developer-1");
        verify(auditService).record(eq("developer-1"), eq("app.join_request_approved"),
                eq("APP_JOIN_REQUEST"), eq("42"), any(), eq(null));
    }

    @Test
    void approvalDoesNotOverrideDisabledMembership() {
        AppJoinRequest pending = request("PENDING", null);
        when(requestMapper.findByIdForUpdate(42L)).thenReturn(pending);
        when(membershipMapper.findByAppAndUser("demo", "user-1"))
                .thenReturn(membership("DISABLED"));

        assertThatThrownBy(() -> service.review("demo", 42L, "APPROVED", "developer-1"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("membership_disabled"));
        verify(membershipMapper, never()).insert(any(AppMembership.class));
    }

    @Test
    void rejectionDoesNotCreateMembership() {
        AppJoinRequest pending = request("PENDING", null);
        pending.setId(42L);
        when(requestMapper.findByIdForUpdate(42L)).thenReturn(pending);
        when(membershipMapper.findByAppAndUser("demo", "user-1")).thenReturn(null);
        when(requestMapper.findRowById(42L)).thenReturn(row("REJECTED", Instant.now()));

        AppJoinRequestResponse response =
                service.review("demo", 42L, "REJECTED", "developer-1");

        assertThat(response.status()).isEqualTo("REJECTED");
        verify(membershipMapper, never()).insert(any(AppMembership.class));
        verify(auditService).record(eq("developer-1"), eq("app.join_request_rejected"),
                eq("APP_JOIN_REQUEST"), eq("42"), any(), eq(null));
    }

    @Test
    void manualMembershipResolvesPendingRequest() {
        AppJoinRequest pending = request("PENDING", null);
        when(requestMapper.findByAppAndUser("demo", "user-1")).thenReturn(pending);

        service.resolveOnManualMembership("demo", "user-1", "admin-1");

        assertThat(pending.getStatus()).isEqualTo("APPROVED");
        assertThat(pending.getReviewedBy()).isEqualTo("admin-1");
        verify(requestMapper).updateById(pending);
        verify(auditService).record(eq("admin-1"), eq("app.join_request_approved"),
                eq("APP_JOIN_REQUEST"), eq("42"), any(), eq(null));
    }

    @Test
    void exposesPendingAndCooldownStates() {
        when(membershipMapper.findByAppAndUser("demo", "user-1")).thenReturn(null);
        when(requestMapper.findByAppAndUser("demo", "user-1"))
                .thenReturn(request("PENDING", null));
        assertThat(service.joinState("demo", "user-1").kind())
                .isEqualTo(AppJoinRequestService.JoinAccessKind.PENDING);

        when(requestMapper.findByAppAndUser("demo", "user-1"))
                .thenReturn(request("REJECTED", Instant.now().minus(Duration.ofHours(2))));
        assertThat(service.joinState("demo", "user-1").kind())
                .isEqualTo(AppJoinRequestService.JoinAccessKind.COOLDOWN);
    }

    private App app(String id, boolean openLogin) {
        App app = new App();
        app.id = id;
        app.name = "Demo";
        app.status = "ACTIVE";
        app.setOpenLogin(openLogin);
        return app;
    }

    private User user(String id, String status) {
        User user = new User();
        user.setId(id);
        user.setStatus(status);
        user.setRole("USER");
        return user;
    }

    private AppMembership membership(String status) {
        AppMembership membership = new AppMembership();
        membership.setAppId("demo");
        membership.setUserId("user-1");
        membership.setStatus(status);
        return membership;
    }

    private AppJoinRequest request(String status, Instant reviewedAt) {
        AppJoinRequest request = new AppJoinRequest();
        request.setId(42L);
        request.setAppId("demo");
        request.setUserId("user-1");
        request.setStatus(status);
        request.setReviewedAt(reviewedAt);
        return request;
    }

    private JoinRequestRow row(String status, Instant reviewedAt) {
        JoinRequestRow row = new JoinRequestRow();
        row.id = 42L;
        row.appId = "demo";
        row.userId = "user-1";
        row.username = "alice";
        row.displayName = "Alice";
        row.status = status;
        row.createdAt = Instant.now();
        row.reviewedAt = reviewedAt;
        return row;
    }
}
