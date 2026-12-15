package com.shyid.auth.oidc;

import com.shyid.common.error.ApiException;
import org.springframework.http.HttpStatus;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class OAuthScopeCatalog {

    public record ScopeDefinition(
            String code,
            String label,
            String description,
            boolean required,
            boolean requiresIdentityScope
    ) {
    }

    // profile 保留为聚合 scope（向后兼容存量客户端），同时提供昵称 / 头像的细粒度授权。
    private static final List<ScopeDefinition> DEFINITIONS = List.of(
            new ScopeDefinition("openid", "基础登录", "获取用户唯一标识，OIDC 必需", true, false),
            new ScopeDefinition("profile:nickname", "昵称", "获取用户名和显示名", false, false),
            new ScopeDefinition("profile:avatar", "头像", "获取头像地址", false, false),
            new ScopeDefinition("profile", "基础资料", "获取用户名、显示名和头像（昵称+头像）", false, false),
            new ScopeDefinition("email", "邮箱资料", "获取邮箱和邮箱验证状态", false, false),
            new ScopeDefinition("app_roles", "当前应用角色", "获取当前身份范围内的应用角色", false, true)
    );

    private static final Set<String> CODES = Set.of(
            "openid", "profile", "profile:nickname", "profile:avatar", "email", "app_roles");

    private OAuthScopeCatalog() {
    }

    public static List<ScopeDefinition> definitions() {
        return DEFINITIONS;
    }

    public static List<String> normalize(List<String> requested, boolean identityScoped) {
        LinkedHashSet<String> selected = new LinkedHashSet<>();
        if (requested == null || requested.isEmpty()) {
            selected.add("openid");
            selected.add("profile");
        } else {
            for (String scope : requested) {
                if (scope == null || scope.isBlank()) {
                    continue;
                }
                String normalized = scope.trim();
                if (!CODES.contains(normalized)) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_scope",
                            "不支持的应用权限：" + normalized);
                }
                selected.add(normalized);
            }
        }
        selected.add("openid");
        if (!identityScoped && selected.contains("app_roles")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_scope",
                    "只有指定了 ShyID 身份范围的应用才能授予 app_roles");
        }
        List<String> ordered = new ArrayList<>();
        for (ScopeDefinition definition : DEFINITIONS) {
            if (selected.contains(definition.code())) {
                ordered.add(definition.code());
            }
        }
        return ordered;
    }
}
