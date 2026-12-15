package com.shyid.auth.oidc;

import com.shyid.common.error.ApiException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OAuthScopeCatalogTest {

    @Test
    void normalizesDuplicateScopesAndKeepsCatalogOrder() {
        List<String> scopes = OAuthScopeCatalog.normalize(
                List.of("profile", "openid", "profile", "email"), false);

        assertThat(scopes).containsExactly("openid", "profile", "email");
    }

    @Test
    void addsDefaultScopesWhenEmpty() {
        assertThat(OAuthScopeCatalog.normalize(null, true))
                .containsExactly("openid", "profile");
    }

    @Test
    void rejectsUnknownScope() {
        assertThatThrownBy(() -> OAuthScopeCatalog.normalize(List.of("admin"), false))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("invalid_scope"));
    }

    @Test
    void requiresIdentityScopeForAppRoles() {
        assertThatThrownBy(() -> OAuthScopeCatalog.normalize(List.of("app_roles"), false))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("invalid_scope"));
        assertThat(OAuthScopeCatalog.normalize(List.of("app_roles"), true))
                .containsExactly("openid", "app_roles");
    }
}
