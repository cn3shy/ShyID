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
                List.of("profile:nickname", "openid", "profile:nickname", "email"));

        assertThat(scopes).containsExactly("openid", "profile:nickname", "email");
    }

    @Test
    void rejectsEmptyScopeRequest() {
        assertThatThrownBy(() -> OAuthScopeCatalog.normalize(null))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("invalid_scope"));
    }

    @Test
    void rejectsUnknownScope() {
        assertThatThrownBy(() -> OAuthScopeCatalog.normalize(List.of("admin")))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("invalid_scope"));
    }

    @Test
    void rejectsRetiredAppRolesScope() {
        assertThatThrownBy(() -> OAuthScopeCatalog.normalize(List.of("app_roles")))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("invalid_scope"));
    }
}
