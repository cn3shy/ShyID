package com.shyid.points.dto;

import java.util.List;

public record AdminPointsResponse(
        long balance,
        List<PointTransactionItem> items,
        long total,
        int page,
        int pageSize
) {
}
