package com.shyid.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shyid.admin.dto.AuditItem;
import com.shyid.admin.dto.AuditQuery;
import com.shyid.common.audit.AuditLog;
import com.shyid.common.audit.AuditLogMapper;
import com.shyid.common.error.ApiException;
import com.shyid.common.web.PageResponse;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class AdminAuditService {

    private final AuditLogMapper auditLogMapper;
    private final UserMapper userMapper;

    public AdminAuditService(AuditLogMapper auditLogMapper, UserMapper userMapper) {
        this.auditLogMapper = auditLogMapper;
        this.userMapper = userMapper;
    }

    public PageResponse<AuditItem> list(String action, int page, int pageSize) {
        return list(new AuditQuery(null, action, null, null, null, page, pageSize));
    }

    public PageResponse<AuditItem> list(AuditQuery criteria) {
        int normalizedPage = Math.max(1, criteria.page());
        int normalizedSize = Math.max(1, Math.min(criteria.pageSize(), 100));
        String query = optional(criteria.query(), 100, "搜索词不能超过 100 个字符");
        String action = optional(criteria.action(), 64, "动作筛选不能超过 64 个字符");
        String targetType = optional(criteria.targetType(), 64, "对象类型筛选不能超过 64 个字符");
        Instant from = parseInstant(criteria.from(), "开始时间格式不正确");
        Instant to = parseInstant(criteria.to(), "结束时间格式不正确");
        if (from != null && to != null && from.isAfter(to)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_time_range",
                    "开始时间不能晚于结束时间");
        }

        QueryWrapper<AuditLog> wrapper = new QueryWrapper<>();
        if (action != null) {
            wrapper.eq("action", action);
        }
        if (targetType != null) {
            wrapper.eq("target_type", targetType);
        }
        if (from != null) {
            wrapper.ge("created_at", from);
        }
        if (to != null) {
            wrapper.le("created_at", to);
        }
        if (query != null) {
            String pattern = likePattern(query);
            List<String> matchingActorIds = matchingActorIds(pattern);
            wrapper.and(nested -> {
                nested.apply("action LIKE {0} ESCAPE '!'", pattern)
                        .or().apply("target_type LIKE {0} ESCAPE '!'", pattern)
                        .or().apply("target_id LIKE {0} ESCAPE '!'", pattern)
                        .or().apply("actor_user_id LIKE {0} ESCAPE '!'", pattern);
                if (!matchingActorIds.isEmpty()) {
                    nested.or().in("actor_user_id", matchingActorIds);
                }
            });
        }
        wrapper.orderByDesc("created_at").orderByDesc("id");
        Page<AuditLog> result = auditLogMapper.selectPage(
                new Page<>(normalizedPage, normalizedSize), wrapper);

        Map<String, User> actors = loadActors(result.getRecords());
        return new PageResponse<>(result.getRecords().stream()
                .map(entry -> toItem(entry, actors.get(entry.getActorUserId())))
                .toList(), result.getTotal(), normalizedPage, normalizedSize);
    }

    private AuditItem toItem(AuditLog entry, User actor) {
        return new AuditItem(
                entry.getId(),
                entry.getActorUserId(),
                actor == null ? null : actor.getUsername(),
                actor == null ? null : actor.getDisplayName(),
                entry.getAction(),
                entry.getTargetType(),
                entry.getTargetId(),
                entry.getDetail(),
                entry.getIpHash(),
                entry.getCreatedAt());
    }

    private List<String> matchingActorIds(String pattern) {
        QueryWrapper<User> wrapper = new QueryWrapper<>();
        wrapper.select("id").and(nested ->
                nested.apply("username LIKE {0} ESCAPE '!'", pattern)
                        .or().apply("display_name LIKE {0} ESCAPE '!'", pattern));
        return userMapper.selectList(wrapper).stream()
                .map(User::getId)
                .filter(Objects::nonNull)
                .toList();
    }

    private Map<String, User> loadActors(List<AuditLog> entries) {
        List<String> actorIds = entries.stream()
                .map(AuditLog::getActorUserId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (actorIds.isEmpty()) {
            return Map.of();
        }
        Map<String, User> actors = new HashMap<>();
        userMapper.selectBatchIds(actorIds).forEach(user -> actors.put(user.getId(), user));
        return actors;
    }

    private String optional(String value, int maxLength, String message) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim();
        if (normalized.length() > maxLength) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_audit_query", message);
        }
        return normalized;
    }

    private Instant parseInstant(String value, String message) {
        String normalized = optional(value, 64, message);
        if (normalized == null) {
            return null;
        }
        try {
            return Instant.parse(normalized);
        } catch (DateTimeParseException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_audit_time", message);
        }
    }

    private String likePattern(String value) {
        return "%" + value
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_") + "%";
    }
}
