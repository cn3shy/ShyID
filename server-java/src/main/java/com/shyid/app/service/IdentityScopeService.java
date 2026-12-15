package com.shyid.app.service;

import com.shyid.app.mapper.AppMembershipMapper;
import com.shyid.app.model.App;
import com.shyid.app.model.AppMembership;
import com.shyid.user.mapper.UserMapper;
import com.shyid.common.error.ApiException;
import com.shyid.user.model.UserRole;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class IdentityScopeService {

    public record ScopeAccess(String scopeAppId, boolean restricted, List<String> roles) {
    }

    /** 返回给客户端 app_roles 的取值。 */
    public static final String ROLE_ADMIN = "Admin";
    public static final String ROLE_USER = "User";

    private final AppMembershipMapper membershipMapper;
    private final UserMapper userMapper;

    public IdentityScopeService(AppMembershipMapper membershipMapper,
                                UserMapper userMapper) {
        this.membershipMapper = membershipMapper;
        this.userMapper = userMapper;
    }

    /**
     * 登录规则：
     * - 公开应用（open_login）：所有 ACTIVE 的 ShyID 用户都可登录；
     *   但被显式禁用（DISABLED）的成员仍会被拦下，相当于应用级封禁。
     * - 非公开应用：必须 ACTIVE 成员。
     *
     * app_roles 由 ShyID 全局身份映射而来：
     * - 全局 Admin / Owner -> Admin；
     * - 全局 Developer 且该应用是自己的（apps.owner_user_id == 用户）-> 可在授权页
     *   选择本次以 Admin 或 User 登录（默认 Admin）；
     * - 其余一律 User（包括不属于自己应用的 Developer）。
     */
    public ScopeAccess resolve(App app, String userId) {
        AppMembership membership = membershipMapper.findByAppAndUser(app.id, userId);
        boolean member = membership != null && "ACTIVE".equals(membership.getStatus());
        if (!app.isOpenLogin()) {
            if (membership == null || !member) {
                throw new ApiException(HttpStatus.FORBIDDEN, "identity_not_in_scope",
                        "该 ShyID 不在当前应用允许的成员范围内。");
            }
        } else if (membership != null && !member) {
            // 公开应用里被管理员显式禁用的成员不允许登录。
            throw new ApiException(HttpStatus.FORBIDDEN, "identity_not_in_scope",
                    "该 ShyID 已被此应用禁用。");
        }

        List<String> roles = mapRoles(app, userId);
        return new ScopeAccess(app.id, true, roles);
    }

    private List<String> mapRoles(App app, String userId) {
        com.shyid.user.model.User user = userMapper.selectById(userId);
        if (user == null) {
            return List.of(ROLE_USER);
        }
        try {
            UserRole role = UserRole.from(user.getRole());
            if (role == UserRole.OWNER || role == UserRole.ADMIN) {
                return List.of(ROLE_ADMIN);
            }
            if (role == UserRole.DEVELOPER && userId.equals(app.ownerUserId)) {
                // 归属应用的 Developer：默认 Admin，授权页可改为 User。
                return List.of(ROLE_ADMIN);
            }
        } catch (IllegalArgumentException ignored) {
            // 未知全局角色按普通用户处理。
        }
        return List.of(ROLE_USER);
    }

    /** 该用户是否为 ShyID 全局 Developer，且当前应用归属于他。 */
    public boolean canChooseRole(App app, String userId) {
        com.shyid.user.model.User user = userMapper.selectById(userId);
        if (user == null || app == null || app.ownerUserId == null) {
            return false;
        }
        try {
            return UserRole.from(user.getRole()) == UserRole.DEVELOPER
                    && userId.equals(app.ownerUserId);
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }
}



