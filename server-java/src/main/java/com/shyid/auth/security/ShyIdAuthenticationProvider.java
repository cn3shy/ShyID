package com.shyid.auth.security;

import com.shyid.auth.throttle.LoginThrottleService;
import com.shyid.user.model.User;
import com.shyid.user.model.UserStatus;
import com.shyid.user.service.UserService;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.WebAuthenticationDetails;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public class ShyIdAuthenticationProvider implements AuthenticationProvider {

    private final UserService userService;
    private final PasswordEncoder passwordEncoder;
    private final LoginThrottleService throttleService;

    public ShyIdAuthenticationProvider(UserService userService, PasswordEncoder passwordEncoder,
                                       LoginThrottleService throttleService) {
        this.userService = userService;
        this.passwordEncoder = passwordEncoder;
        this.throttleService = throttleService;
    }

    @Override
    public Authentication authenticate(Authentication authentication) throws AuthenticationException {
        String username = authentication.getName();
        String password = authentication.getCredentials() == null
                ? "" : authentication.getCredentials().toString();
        String ip = remoteAddress(authentication);

        if (throttleService.isLocked(ip, username)) {
            throw new LockedException("Too many login attempts");
        }

        User user = userService.findByUsername(username);
        if (user == null || user.getPasswordHash() == null
                || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throttleService.recordFailure(ip, username);
            throw new BadCredentialsException("Invalid username or password");
        }
        if (!UserStatus.ACTIVE.name().equals(user.getStatus())) {
            throttleService.recordFailure(ip, username);
            throw new DisabledException("User is not active");
        }

        throttleService.reset(ip, username);
        org.springframework.security.core.userdetails.User principal = userService.toSecurityUser(user);
        List<GrantedAuthority> authorities = new ArrayList<>(principal.getAuthorities());
        authorities.add(FactorGrantedAuthority
                .withAuthority(FactorGrantedAuthority.PASSWORD_AUTHORITY)
                .issuedAt(Instant.now())
                .build());
        return UsernamePasswordAuthenticationToken.authenticated(principal, null, authorities);
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
    }

    private String remoteAddress(Authentication authentication) {
        Object details = authentication.getDetails();
        if (details instanceof WebAuthenticationDetails webDetails) {
            return webDetails.getRemoteAddress();
        }
        return "unknown";
    }
}
