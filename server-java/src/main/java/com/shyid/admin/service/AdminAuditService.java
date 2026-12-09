package com.shyid.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shyid.admin.dto.AuditItem;
import com.shyid.common.audit.AuditLog;
import com.shyid.common.audit.AuditLogMapper;
import com.shyid.common.web.PageResponse;
import org.springframework.stereotype.Service;

@Service
public class AdminAuditService {

    private final AuditLogMapper auditLogMapper;

    public AdminAuditService(AuditLogMapper auditLogMapper) {
        this.auditLogMapper = auditLogMapper;
    }

    public PageResponse<AuditItem> list(String action, int page, int pageSize) {
        int normalizedPage = Math.max(1, page);
        int normalizedSize = Math.max(1, Math.min(pageSize, 100));
        QueryWrapper<AuditLog> wrapper = new QueryWrapper<>();
        if (action != null && !action.isBlank()) {
            wrapper.eq("action", action.trim());
        }
        wrapper.orderByDesc("created_at");
        Page<AuditLog> result = auditLogMapper.selectPage(
                new Page<>(normalizedPage, normalizedSize), wrapper);
        return new PageResponse<>(result.getRecords().stream()
                .map(entry -> new AuditItem(entry.getId(), entry.getActorUserId(), entry.getAction(),
                        entry.getTargetType(), entry.getTargetId(), entry.getIpHash(),
                        entry.getCreatedAt()))
                .toList(), result.getTotal(), normalizedPage, normalizedSize);
    }
}
