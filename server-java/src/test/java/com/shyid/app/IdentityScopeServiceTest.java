package com.shyid.app;

import com.shyid.app.mapper.AppMembershipMapper;
import com.shyid.app.model.App;
import com.shyid.app.model.AppMembership;
import com.shyid.app.service.IdentityScopeService;
import com.shyid.common.error.ApiException;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IdentityScopeServiceTest {

    private AppMembershipMapper membershipMapper;
    private UserMapper userMapper;
    private IdentityScopeService service;
    private App app;

    @BeforeEach
    void setUp() {
        membershipMapper = mock(AppMembershipMapper.class);
        userMapper = mock(UserMapper.class);
        service = new IdentityScopeService(membershipMapper, userMapper);

        app = new App();
        app.id = "target";
        app.status = "ACTIVE";
    }

    private User userWithRole(String role) {
        User user = new User();
        user.setId("user-id");
        user.setRole(role);
        return user;
    }

    private AppMembership membership(String status) {
        AppMembership membership = new AppMembership();
        membership.setId(7L);
        membership.setStatus(status);
        return membership;
    }

    @Test
    void activeMembershipResolvesWithMappedRoles() {
        when(membershipMapper.findByAppAndUser("target", "user-id")).thenReturn(membership("ACTIVE"));
        when(userMapper.selectById("user-id")).thenReturn(userWithRole("USER"));

        IdentityScopeService.ScopeAccess access = service.resolve(app, "user-id");

        assertThat(access.scopeAppId()).isEqualTo("target");
        assertThat(access.restricted()).isTrue();
        assertThat(access.roles()).isEqualTo(List.of(IdentityScopeService.ROLE_USER));
    }


    @Test
    void globalOwnerAndAdminMapToAdmin() {
        when(membershipMapper.findByAppAndUser("target", "user-id")).thenReturn(membership("ACTIVE"));
        when(userMapper.selectById("user-id")).thenReturn(userWithRole("OWNER"));
        assertThat(service.resolve(app, "user-id").roles())
                .isEqualTo(List.of(IdentityScopeService.ROLE_ADMIN));

        when(userMapper.selectById("user-id")).thenReturn(userWithRole("ADMIN"));
        assertThat(service.resolve(app, "user-id").roles())
                .isEqualTo(List.of(IdentityScopeService.ROLE_ADMIN));
    }

    @Test
    void developerOwnsAppMapsToAdminAndCanChoose() {
        app.ownerUserId = "user-id";
        when(membershipMapper.findByAppAndUser("target", "user-id")).thenReturn(membership("ACTIVE"));
        when(userMapper.selectById("user-id")).thenReturn(userWithRole("DEVELOPER"));

        assertThat(service.resolve(app, "user-id").roles())
                .isEqualTo(List.of(IdentityScopeService.ROLE_ADMIN));
        assertThat(service.canChooseRole(app, "user-id")).isTrue();
    }

    @Test
    void developerWithoutOwnershipStaysUser() {
        app.ownerUserId = "other-user";
        when(membershipMapper.findByAppAndUser("target", "user-id")).thenReturn(membership("ACTIVE"));
        when(userMapper.selectById("user-id")).thenReturn(userWithRole("DEVELOPER"));

        assertThat(service.resolve(app, "user-id").roles())
                .isEqualTo(List.of(IdentityScopeService.ROLE_USER));
        assertThat(service.canChooseRole(app, "user-id")).isFalse();
    }

    @Test
    void rejectsUserWithoutMembership() {
        assertThatThrownBy(() -> service.resolve(app, "user-id"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("identity_not_in_scope"));
    }

    @Test
    void rejectsDisabledMembership() {
        when(membershipMapper.findByAppAndUser("target", "user-id")).thenReturn(membership("DISABLED"));

        assertThatThrownBy(() -> service.resolve(app, "user-id"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("identity_not_in_scope"));
    }

    @Test
    void publicAppAllowsUsersWithoutMembership() {
        app.setOpenLogin(true);
        when(membershipMapper.findByAppAndUser("target", "user-id")).thenReturn(null);
        when(userMapper.selectById("user-id")).thenReturn(userWithRole("USER"));

        IdentityScopeService.ScopeAccess access = service.resolve(app, "user-id");

        assertThat(access.restricted()).isTrue();
        assertThat(access.roles()).isEqualTo(List.of(IdentityScopeService.ROLE_USER));
    }

    @Test
    void publicAppStillBlocksDisabledMember() {
        app.setOpenLogin(true);
        when(membershipMapper.findByAppAndUser("target", "user-id")).thenReturn(membership("DISABLED"));

        assertThatThrownBy(() -> service.resolve(app, "user-id"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("identity_not_in_scope"));
    }

    @Test
    void publicAppAdminStillMapsToAdmin() {
        app.setOpenLogin(true);
        when(membershipMapper.findByAppAndUser("target", "user-id")).thenReturn(null);
        when(userMapper.selectById("user-id")).thenReturn(userWithRole("ADMIN"));

        assertThat(service.resolve(app, "user-id").roles())
                .isEqualTo(List.of(IdentityScopeService.ROLE_ADMIN));
    }
}



