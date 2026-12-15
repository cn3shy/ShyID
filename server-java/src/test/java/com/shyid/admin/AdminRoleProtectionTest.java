package com.shyid.admin;

import com.shyid.admin.dto.ResetPasswordResponse;
import com.shyid.admin.service.AdminUserService;
import com.shyid.auth.service.SessionService;
import com.shyid.auth.service.UserAuthorizationCleanup;
import com.shyid.common.audit.AuditService;
import com.shyid.common.error.ApiException;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import com.shyid.user.model.UserRole;
import com.shyid.user.model.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminRoleProtectionTest {

    private UserMapper userMapper;
    private AdminUserService service;
    private User admin;

    @BeforeEach
    void setUp() {
        userMapper = mock(UserMapper.class);
        SessionService sessionService = mock(SessionService.class);
        UserAuthorizationCleanup authorizationCleanup = mock(UserAuthorizationCleanup.class);
        AuditService auditService = mock(AuditService.class);
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        when(passwordEncoder.encode(anyString())).thenReturn("encoded");
        service = new AdminUserService(userMapper, sessionService, authorizationCleanup,
                auditService, passwordEncoder);

        admin = new User();
        admin.setId("admin-id");
        admin.setRole(UserRole.ADMIN.name());
        admin.setStatus(UserStatus.ACTIVE.name());
        when(userMapper.selectById("admin-id")).thenReturn(admin);
    }

    @Test
    void adminCannotResetAnotherAdmin() {
        assertThatThrownBy(() -> service.resetPassword("admin-id", "admin-actor", false))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void ownerCanResetAdmin() {
        ResetPasswordResponse response = service.resetPassword("admin-id", "owner-id", true);

        assertThat(response.temporaryPassword()).isNotBlank();
        assertThat(admin.isMustChangePassword()).isTrue();
        verify(userMapper).updateById(admin);
    }
}
