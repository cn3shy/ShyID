package com.shyid.app.service;

import com.shyid.app.mapper.AppMapper;
import com.shyid.app.mapper.AppMembershipMapper;
import com.shyid.app.model.App;
import com.shyid.app.model.AppMembership;
import com.shyid.common.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class IdentityScopeService {

    public record ScopeAccess(String scopeAppId, boolean restricted, List<String> roles) {
    }

    private final AppMapper appMapper;
    private final AppMembershipMapper membershipMapper;

    public IdentityScopeService(AppMapper appMapper, AppMembershipMapper membershipMapper) {
        this.appMapper = appMapper;
        this.membershipMapper = membershipMapper;
    }

    public ScopeAccess resolve(App app, String userId) {
        if (app.identityScopeAppId == null || app.identityScopeAppId.isBlank()) {
            return new ScopeAccess("shyid", false, List.of());
        }
        App scopeApp = appMapper.selectById(app.identityScopeAppId);
        if (scopeApp == null || !"ACTIVE".equals(scopeApp.status)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "identity_not_in_scope",
                    "目标应用身份范围不可用。");
        }
        AppMembership membership = membershipMapper.findByAppAndUser(scopeApp.id, userId);
        if (membership == null || !"ACTIVE".equals(membership.getStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "identity_not_in_scope",
                    "该 ShyID 不在应用允许的身份范围内。");
        }
        return new ScopeAccess(scopeApp.id, true, List.of(membership.getRole()));
    }
}
