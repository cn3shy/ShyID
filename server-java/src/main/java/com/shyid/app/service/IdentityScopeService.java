package com.shyid.app.service;

import com.shyid.app.mapper.AppMemberRoleMapper;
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

    private final AppMembershipMapper membershipMapper;
    private final AppMemberRoleMapper roleMapper;

    public IdentityScopeService(AppMembershipMapper membershipMapper,
                                AppMemberRoleMapper roleMapper) {
        this.membershipMapper = membershipMapper;
        this.roleMapper = roleMapper;
    }

    /**
     * Every application now has its own explicit membership list. A user must
     * be an ACTIVE member before OAuth login is allowed.
     */
    public ScopeAccess resolve(App app, String userId) {
        AppMembership membership = membershipMapper.findByAppAndUser(app.id, userId);
        if (membership == null || !"ACTIVE".equals(membership.getStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "identity_not_in_scope",
                    "该 ShyID 不在当前应用允许的成员范围内。");
        }
        return new ScopeAccess(app.id, true, roleMapper.findRoles(membership.getId()));
    }
}
