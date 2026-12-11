package com.shyid.integration.service;

import com.shyid.integration.dto.InternalMemberResponse;
import com.shyid.integration.dto.InternalUserResponse;
import com.shyid.app.mapper.AppMembershipMapper;
import com.shyid.app.model.MembershipRow;
import com.shyid.common.error.ApiException;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

import java.util.List;

/** Read-only internal lookups for users and app memberships. */
@Service
public class InternalUserService {

    private final UserMapper userMapper;
    private final AppMembershipMapper membershipMapper;
    private final InternalGuardService guard;

    public InternalUserService(UserMapper userMapper,
                               AppMembershipMapper membershipMapper,
                               InternalGuardService guard) {
        this.userMapper = userMapper;
        this.membershipMapper = membershipMapper;
        this.guard = guard;
    }

    public InternalUserResponse getUser(Jwt jwt, String userId) {
        String appId = guard.requireAppId(jwt);
        guard.requireUserAuthorized(jwt, appId, userId);
        User user = userMapper.selectById(userId);
        if (user == null || "DELETED".equals(user.getStatus())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "user_not_found", "用户不存在。");
        }
        return new InternalUserResponse(user.getId(), user.getUsername(),
                user.getDisplayName(), user.getAvatarUrl(), user.getCreatedAt());
    }

    public InternalMemberResponse getMember(Jwt jwt, String appId, String userId) {
        guard.requireAppIdMatch(jwt, appId);
        User user = userMapper.selectById(userId);
        if (user == null || "DELETED".equals(user.getStatus())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "user_not_found", "用户不存在。");
        }
        List<MembershipRow> rows = membershipMapper.listWithUsers(appId).stream()
                .filter(row -> row.userId.equals(userId) && "ACTIVE".equals(row.status))
                .toList();
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "membership_not_found",
                    "用户不是该应用的成员。");
        }
        // Multi-source rows (MANUAL/DEFAULT/VIP) are all ACTIVE roles; report
        // the manual one first, VIP next; consumers may inspect `source`.
        MembershipRow chosen = rows.stream()
                .filter(row -> "MANUAL".equals(row.source))
                .findFirst()
                .orElse(rows.getFirst());
        return new InternalMemberResponse(appId, userId, user.getUsername(),
                user.getDisplayName(), chosen.role, chosen.status, chosen.source,
                chosen.expiresAt);
    }
}
