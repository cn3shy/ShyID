package com.shyid.app;

import com.shyid.app.dto.AppResponse;
import com.shyid.app.dto.UpdateAppOwnerRequest;
import com.shyid.app.dto.UpdateAppRequest;
import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.mapper.UserConsentMapper;
import com.shyid.app.model.App;
import com.shyid.app.service.AdminAppService;
import com.shyid.app.service.AppJoinRequestService;
import com.shyid.common.audit.AuditService;
import com.shyid.common.error.ApiException;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminAppServiceOwnerTest {

    private final AppMapper appMapper = mock(AppMapper.class);
    private final UserMapper userMapper = mock(UserMapper.class);
    private final AuditService auditService = mock(AuditService.class);
    private final AppJoinRequestService joinRequestService = mock(AppJoinRequestService.class);
    private final AdminAppService service = new AdminAppService(
            appMapper, mock(AppClientMapper.class), mock(UserConsentMapper.class),
            userMapper, mock(RegisteredClientRepository.class), auditService,
            joinRequestService);

    @Test
    void changesOwnerToActiveDeveloper() {
        App app = app();
        User target = user("developer-2", "DEVELOPER", "ACTIVE");
        when(appMapper.selectById("demo")).thenReturn(app);
        when(userMapper.selectById("developer-2")).thenReturn(target);
        when(userMapper.selectBatchIds(any())).thenReturn(List.of(target));

        AppResponse response = service.changeOwner("demo",
                new UpdateAppOwnerRequest("developer-2"), "admin-1");

        assertThat(response.ownerUserId()).isEqualTo("developer-2");
        assertThat(app.ownerUserId).isEqualTo("developer-2");
        verify(appMapper).updateById(app);
        verify(auditService).record(eq("admin-1"), eq("app.owner_changed"),
                eq("APP"), eq("demo"), any(), eq(null));
    }

    @Test
    void rejectsRegularUserAsOwner() {
        when(appMapper.selectById("demo")).thenReturn(app());
        when(userMapper.selectById("user-1"))
                .thenReturn(user("user-1", "USER", "ACTIVE"));

        assertThatThrownBy(() -> service.changeOwner("demo",
                new UpdateAppOwnerRequest("user-1"), "admin-1"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("invalid_app_owner"));
        verify(appMapper, never()).updateById(any(App.class));
    }

    @Test
    void rejectsInactiveOwner() {
        when(appMapper.selectById("demo")).thenReturn(app());
        when(userMapper.selectById("developer-2"))
                .thenReturn(user("developer-2", "DEVELOPER", "DISABLED"));

        assertThatThrownBy(() -> service.changeOwner("demo",
                new UpdateAppOwnerRequest("developer-2"), "admin-1"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("invalid_app_owner"));
        verify(appMapper, never()).updateById(any(App.class));
        verify(auditService, never()).record(any(), any(), any(), any(), any(), any());
    }

    @Test
    void unchangedOwnerIsIdempotentWithoutAudit() {
        App app = app();
        User current = user("developer-1", "DEVELOPER", "ACTIVE");
        when(appMapper.selectById("demo")).thenReturn(app);
        when(userMapper.selectById("developer-1")).thenReturn(current);
        when(userMapper.selectBatchIds(any())).thenReturn(List.of(current));

        AppResponse response = service.changeOwner("demo",
                new UpdateAppOwnerRequest("developer-1"), "admin-1");

        assertThat(response.ownerUserId()).isEqualTo("developer-1");
        verify(appMapper, never()).updateById(any(App.class));
        verify(auditService, never()).record(any(), any(), any(), any(), any(), any());
    }

    @Test
    void openingAppCancelsPendingJoinRequests() {
        App app = app();
        app.setOpenLogin(false);
        when(appMapper.selectById("demo")).thenReturn(app);
        when(userMapper.selectBatchIds(any())).thenReturn(List.of());

        service.updateApp("demo",
                new UpdateAppRequest(null, null, null, null, null, true),
                "admin-1", true);

        verify(joinRequestService).cancelPendingForOpenLogin("demo", "admin-1");
    }

    private App app() {
        App app = new App();
        app.id = "demo";
        app.name = "Demo";
        app.ownerUserId = "developer-1";
        app.status = "ACTIVE";
        app.setOpenLogin(false);
        return app;
    }

    private User user(String id, String role, String status) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        user.setStatus(status);
        return user;
    }
}
