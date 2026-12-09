package com.shyid.auth.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;

@Service
public class UserAuthorizationCleanup {

    private final JdbcTemplate jdbcTemplate;

    public UserAuthorizationCleanup(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void revokeAll(String userId) {
        jdbcTemplate.update("DELETE FROM oauth2_authorization WHERE principal_name = ?", userId);
        jdbcTemplate.update("DELETE FROM oauth2_authorization_consent WHERE principal_name = ?", userId);
        jdbcTemplate.update("""
                UPDATE oauth2_refresh_token_history
                   SET status = 'REVOKED', rotated_at = ?
                 WHERE user_id = ? AND status = 'ACTIVE'
                """, Timestamp.from(Instant.now()), userId);
    }
}
