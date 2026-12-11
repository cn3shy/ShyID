package com.shyid.dock;

import java.time.Instant;

/**
 * Public dock verification payload. Only reachable for ACTIVE apps; anything
 * else answers 404 dock_not_found so the page shows the uniform
 * 「编号无效或已离港」 message.
 */
public record DockInfoResponse(
        String dockNo,
        String appName,
        String logoUrl,
        String homepageUrl,
        Instant dockedAt
) {
}
