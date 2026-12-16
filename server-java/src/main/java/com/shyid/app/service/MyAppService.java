package com.shyid.app.service;

import com.shyid.app.dto.MyAppResponse;
import com.shyid.app.mapper.UserConsentMapper;
import com.shyid.app.model.MyAppRow;
import com.shyid.common.audit.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class MyAppService {

    private final UserConsentMapper userConsentMapper;
    private final AuditService auditService;

    public MyAppService(UserConsentMapper userConsentMapper, AuditService auditService) {
        this.userConsentMapper = userConsentMapper;
        this.auditService = auditService;
    }

    public List<MyAppResponse> list(String userId) {
        Map<String, MyAppResponse> apps = new LinkedHashMap<>();
        for (MyAppRow row : userConsentMapper.listByPrincipal(userId)) {
            apps.putIfAbsent(row.appId,
                    new MyAppResponse(row.appId, row.name, row.logoUrl, row.homepageUrl));
        }
        return List.copyOf(apps.values());
    }

    @Transactional
    public void revoke(String userId, String appId) {
        int refreshTokens = userConsentMapper.revokeRefreshTokensForUserApp(
                userId, appId, Timestamp.from(Instant.now()));
        int authorizations = userConsentMapper.deleteAuthorizations(userId, appId);
        int consents = userConsentMapper.deleteConsents(userId, appId);
        if (refreshTokens > 0 || authorizations > 0 || consents > 0) {
            auditService.record(userId, "app.consent_revoked", "APP", appId, null, null);
        }
    }
}
