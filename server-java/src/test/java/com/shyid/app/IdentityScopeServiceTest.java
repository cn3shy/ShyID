package com.shyid.app;

import com.shyid.app.mapper.AppMapper;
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

    private AppMapper appMapper;
    private AppMembershipMapper membershipMapper;
    private IdentityScopeService service;
    private App app;
    private App scopeApp;

    @BeforeEach
    void setUp() {
        appMapper = mock(AppMapper.class);
        membershipMapper = mock(AppMembershipMapper.class);
        service = new IdentityScopeService(appMapper, membershipMapper);

        app = new App();
        app.id = "target";
        app.identityScopeAppId = "scope";
        scopeApp = new App();
        scopeApp.id = "scope";
        scopeApp.status = "ACTIVE";
        when(appMapper.selectById("target")).thenReturn(app);
        when(appMapper.selectById("scope")).thenReturn(scopeApp);
    }

    @Test
    void allScopeReturnsShyIdWithoutRestriction() {
        app.identityScopeAppId = null;

        IdentityScopeService.ScopeAccess access = service.resolve(app, "user-id");

        assertThat(access.scopeAppId()).isEqualTo("shyid");
        assertThat(access.restricted()).isFalse();
        assertThat(access.roles()).isEmpty();
    }

    @Test
    void appScopeRequiresActiveMembership() {
        AppMembership membership = new AppMembership();
        membership.setRole("manager");
        membership.setStatus("ACTIVE");
        when(membershipMapper.findByAppAndUser("scope", "user-id")).thenReturn(membership);

        IdentityScopeService.ScopeAccess access = service.resolve(app, "user-id");

        assertThat(access.scopeAppId()).isEqualTo("scope");
        assertThat(access.restricted()).isTrue();
        assertThat(access.roles()).isEqualTo(List.of("manager"));
    }

    @Test
    void rejectsUserWithoutMembership() {
        assertThatThrownBy(() -> service.resolve(app, "user-id"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("identity_not_in_scope"));
    }
}
