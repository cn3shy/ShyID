package com.shyid.app;

import com.shyid.app.mapper.AppMemberRoleMapper;
import com.shyid.app.mapper.AppMembershipMapper;
import com.shyid.app.model.App;
import com.shyid.app.model.AppMembership;
import com.shyid.app.service.IdentityScopeService;
import com.shyid.common.error.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IdentityScopeServiceTest {

    private AppMemberRoleMapper roleMapper;
    private AppMembershipMapper membershipMapper;
    private IdentityScopeService service;
    private App app;
    private App scopeApp;

    @BeforeEach
    void setUp() {
        roleMapper = mock(AppMemberRoleMapper.class);
        membershipMapper = mock(AppMembershipMapper.class);
        service = new IdentityScopeService(membershipMapper, roleMapper);

        app = new App();
        app.id = "target";
        app.status = "ACTIVE";
    }

    @Test
    void activeMembershipReturnsAppRoles() {
        AppMembership membership = new AppMembership();
        membership.setId(7L);
        membership.setStatus("ACTIVE");
        when(membershipMapper.findByAppAndUser("target", "user-id")).thenReturn(membership);
        when(roleMapper.findRoles(7L)).thenReturn(List.of("ADMIN"));

        IdentityScopeService.ScopeAccess access = service.resolve(app, "user-id");

        assertThat(access.scopeAppId()).isEqualTo("target");
        assertThat(access.restricted()).isTrue();
        assertThat(access.roles()).isEqualTo(List.of("ADMIN"));
    }

    @Test
    void appScopeRequiresActiveMembership() {
        AppMembership membership = new AppMembership();
        membership.setId(7L);
        membership.setStatus("ACTIVE");
        when(membershipMapper.findByAppAndUser("target", "user-id")).thenReturn(membership);
        when(roleMapper.findRoles(7L)).thenReturn(List.of("ADMIN"));

        IdentityScopeService.ScopeAccess access = service.resolve(app, "user-id");

        assertThat(access.scopeAppId()).isEqualTo("target");
        assertThat(access.restricted()).isTrue();
        assertThat(access.roles()).isEqualTo(List.of("ADMIN"));
    }

    @Test
    void rejectsUserWithoutMembership() {
        assertThatThrownBy(() -> service.resolve(app, "user-id"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("identity_not_in_scope"));
    }
}
