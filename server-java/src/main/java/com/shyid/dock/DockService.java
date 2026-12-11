package com.shyid.dock;

import com.shyid.admin.mapper.SettingMapper;
import com.shyid.admin.model.Setting;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.model.App;
import com.shyid.common.error.ApiException;
import com.shyid.common.ratelimit.RateLimitService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Objects;

/**
 * Dock number verification (badge system). Global kill switch lives in the
 * {@code badge.enabled} setting (default on). Disabled or unknown dock numbers
 * answer with the same 404 so the public page cannot enumerate apps.
 */
@Service
public class DockService {

    private static final Duration DOCK_WINDOW = Duration.ofMinutes(1);
    private static final int DOCK_LIMIT_PER_MINUTE = 60;

    private final AppMapper appMapper;
    private final SettingMapper settingMapper;
    private final RateLimitService rateLimitService;

    public DockService(AppMapper appMapper, SettingMapper settingMapper,
                       RateLimitService rateLimitService) {
        this.appMapper = appMapper;
        this.settingMapper = settingMapper;
        this.rateLimitService = rateLimitService;
    }

    public DockInfoResponse verify(String dockNo, String clientIp) {
        requireBadgeEnabled();
        if (!rateLimitService.tryAcquire("dock", clientIp, DOCK_LIMIT_PER_MINUTE, DOCK_WINDOW)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "too_many_requests",
                    "请求太频繁，请稍后再试。");
        }
        App app = appMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<App>()
                        .eq("dock_no", normalize(dockNo)));
        if (app == null || !"ACTIVE".equals(app.status)) {
            throw notFound();
        }
        return new DockInfoResponse(app.dockNo, app.name, app.logoUrl, app.homepageUrl,
                app.createdAt);
    }

    /** Returns the active app behind a dock number, or null (404 semantics). */
    public App requireBadgeableApp(String dockNo) {
        requireBadgeEnabled();
        App app = appMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<App>()
                        .eq("dock_no", normalize(dockNo)));
        return app == null || !"ACTIVE".equals(app.status) ? null : app;
    }

    private void requireBadgeEnabled() {
        Setting setting = settingMapper.selectById("badge.enabled");
        if (setting != null && "false".equalsIgnoreCase(unquote(setting.value))) {
            throw notFound();
        }
    }

    private static String unquote(String json) {
        if (json == null) {
            return "";
        }
        return json.trim().replaceAll("^\"|\"$", "");
    }

    /** Dock numbers are generated SHY-XXXXXXXX; reject anything else early. */
    private static String normalize(String dockNo) {
        if (dockNo == null || !dockNo.matches("(?i)SHY-[A-Z2-7]{8}")) {
            throw notFound();
        }
        return dockNo.toUpperCase(java.util.Locale.ROOT);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "dock_not_found", "编号无效或已离港");
    }

    public static boolean isUsable(App app) {
        return app != null && Objects.nonNull(app.dockNo) && "ACTIVE".equals(app.status);
    }
}
