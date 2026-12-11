package com.shyid.dock;

import com.shyid.app.model.App;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/**
 * Static dock badges (footer, like an ICP number). Content only depends on the
 * immutable dock number, so responses are cached for a year. The badge is
 * rendered as inline SVG; no CORS or cookies are involved.
 */
@RestController
public class DockBadgeController {

    private final DockService dockService;

    public DockBadgeController(DockService dockService) {
        this.dockService = dockService;
    }

    @GetMapping("/badges/{dockNo}/docked-{variant}.svg")
    public ResponseEntity<String> badge(@PathVariable String dockNo,
                                        @PathVariable String variant) {
        App app = dockService.requireBadgeableApp(dockNo);
        if (app == null || !("light".equals(variant) || "dark".equals(variant))) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .contentType(MediaType.TEXT_PLAIN)
                    .body("badge not found");
        }
        String svg = BadgeSvg.render(app.dockNo, "dark".equals(variant));
        return ResponseEntity.ok()
                .contentType(MediaType.valueOf("image/svg+xml"))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic()
                        .immutable())
                .body(svg);
    }
}
