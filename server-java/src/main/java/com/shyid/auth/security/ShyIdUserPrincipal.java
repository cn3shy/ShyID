package com.shyid.auth.security;

import com.shyid.user.model.User;
import com.shyid.user.model.UserStatus;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

/**
 * Authentication name is the immutable user UUID (OIDC sub / consent
 * principal_name). The human username is kept separately for display and
 * login lookup only.
 */
public final class ShyIdUserPrincipal implements UserDetails {

    private final String id;
    private final String username;
    private final String displayName;
    private final String passwordHash;
    private final String role;
    private final String status;
    private final boolean mustChangePassword;

    public ShyIdUserPrincipal(String id, String username, String displayName, String passwordHash,
                              String role, String status, boolean mustChangePassword) {
        this.id = id;
        this.username = username;
        this.displayName = displayName;
        this.passwordHash = passwordHash;
        this.role = role;
        this.status = status;
        this.mustChangePassword = mustChangePassword;
    }

    public static ShyIdUserPrincipal from(User user) {
        return new ShyIdUserPrincipal(user.getId(), user.getUsername(), user.getDisplayName(),
                user.getPasswordHash(), user.getRole(), user.getStatus(), user.isMustChangePassword());
    }

    public String getId() {
        return id;
    }

    public String getUsernameValue() {
        return username;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getRole() {
        return role;
    }

    public String getStatus() {
        return status;
    }

    public boolean isMustChangePassword() {
        return mustChangePassword;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return id;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return UserStatus.ACTIVE.name().equals(status);
    }
}
