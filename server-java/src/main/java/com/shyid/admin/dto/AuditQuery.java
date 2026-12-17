package com.shyid.admin.dto;

public record AuditQuery(
        String query,
        String action,
        String targetType,
        String from,
        String to,
        int page,
        int pageSize
) {
}
