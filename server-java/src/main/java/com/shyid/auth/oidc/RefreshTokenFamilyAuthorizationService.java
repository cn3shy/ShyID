package com.shyid.auth.oidc;

import com.shyid.common.audit.AuditService;
import com.shyid.common.crypto.HashUtil;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Records refresh-token families and revokes the whole family when a rotated
 * token is replayed. SAS 7.1.3 itself returns invalid_grant but keeps the newly
 * issued token valid, which this decorator closes.
 */
public class RefreshTokenFamilyAuthorizationService implements OAuth2AuthorizationService {

    private final OAuth2AuthorizationService delegate;
    private final JdbcTemplate jdbcTemplate;
    private final AuditService auditService;

    public RefreshTokenFamilyAuthorizationService(OAuth2AuthorizationService delegate,
                                                  JdbcTemplate jdbcTemplate,
                                                  AuditService auditService) {
        this.delegate = delegate;
        this.jdbcTemplate = jdbcTemplate;
        this.auditService = auditService;
    }

    @Override
    public void save(OAuth2Authorization authorization) {
        delegate.save(authorization);
        record(authorization);
    }

    @Override
    public void remove(OAuth2Authorization authorization) {
        delegate.remove(authorization);
        jdbcTemplate.update("""
                UPDATE oauth2_refresh_token_history
                   SET status = 'REVOKED', rotated_at = ?
                 WHERE authorization_id = ? AND status = 'ACTIVE'
                """, Timestamp.from(Instant.now()), authorization.getId());
    }

    @Override
    public OAuth2Authorization findById(String id) {
        return delegate.findById(id);
    }

    @Override
    public OAuth2Authorization findByToken(String token, OAuth2TokenType tokenType) {
        OAuth2Authorization authorization = delegate.findByToken(token, tokenType);
        if (authorization == null && OAuth2TokenType.REFRESH_TOKEN.equals(tokenType)) {
            detectReplay(token);
        }
        return authorization;
    }

    private void record(OAuth2Authorization authorization) {
        OAuth2Authorization.Token<OAuth2RefreshToken> refreshToken = authorization.getRefreshToken();
        if (refreshToken == null || refreshToken.getToken() == null) {
            return;
        }
        String tokenHash = HashUtil.sha256Hex(refreshToken.getToken().getTokenValue());
        List<Map<String, Object>> active = jdbcTemplate.queryForList("""
                SELECT token_hash, family_id
                  FROM oauth2_refresh_token_history
                 WHERE authorization_id = ? AND status = 'ACTIVE'
                 ORDER BY issued_at DESC
                 LIMIT 1
                """, authorization.getId());
        Instant now = Instant.now();
        Timestamp timestamp = Timestamp.from(now);

        if (active.isEmpty()) {
            insert(tokenHash, UUID.randomUUID().toString(), authorization, timestamp);
            return;
        }

        Map<String, Object> current = active.getFirst();
        String currentHash = String.valueOf(current.get("token_hash"));
        if (currentHash.equals(tokenHash)) {
            return;
        }

        String familyId = String.valueOf(current.get("family_id"));
        jdbcTemplate.update("""
                UPDATE oauth2_refresh_token_history
                   SET status = 'ROTATED', rotated_at = ?
                 WHERE token_hash = ? AND status = 'ACTIVE'
                """, timestamp, currentHash);
        insert(tokenHash, familyId, authorization, timestamp);
    }

    private void insert(String tokenHash, String familyId, OAuth2Authorization authorization,
                        Timestamp timestamp) {
        String userId = authorization.getPrincipalName();
        if (userId == null || userId.length() > 36) {
            userId = "";
        }
        jdbcTemplate.update("""
                INSERT INTO oauth2_refresh_token_history
                    (token_hash, family_id, authorization_id, client_id, user_id,
                     issued_at, rotated_at, status)
                VALUES (?, ?, ?, ?, ?, ?, NULL, 'ACTIVE')
                """, tokenHash, familyId, authorization.getId(),
                authorization.getRegisteredClientId(), userId, timestamp);
    }

    private void detectReplay(String tokenValue) {
        String tokenHash = HashUtil.sha256Hex(tokenValue);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT family_id, status
                  FROM oauth2_refresh_token_history
                 WHERE token_hash = ?
                 LIMIT 1
                """, tokenHash);
        if (rows.isEmpty()) {
            return;
        }
        Map<String, Object> row = rows.getFirst();
        String status = String.valueOf(row.get("status"));
        if (!"ROTATED".equals(status) && !"REVOKED".equals(status)) {
            return;
        }

        String familyId = String.valueOf(row.get("family_id"));
        List<String> authorizationIds = jdbcTemplate.queryForList("""
                SELECT DISTINCT authorization_id
                  FROM oauth2_refresh_token_history
                 WHERE family_id = ?
                """, String.class, familyId);
        for (String authorizationId : authorizationIds) {
            jdbcTemplate.update("DELETE FROM oauth2_authorization WHERE id = ?", authorizationId);
        }
        jdbcTemplate.update("""
                UPDATE oauth2_refresh_token_history
                   SET status = 'REVOKED', rotated_at = ?
                 WHERE family_id = ? AND status = 'ACTIVE'
                """, Timestamp.from(Instant.now()), familyId);
        auditService.record(null, "oauth.refresh_replay_detected", "OAUTH_FAMILY",
                familyId, null, null);
    }
}
