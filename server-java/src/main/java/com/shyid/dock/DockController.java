package com.shyid.dock;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/docks")
public class DockController {

    private final DockService dockService;

    public DockController(DockService dockService) {
        this.dockService = dockService;
    }

    /** Public, IP rate limited, exposed fields are app-public information only. */
    @GetMapping("/{dockNo}")
    public DockInfoResponse verify(@PathVariable String dockNo,
                                   jakarta.servlet.http.HttpServletRequest request) {
        return dockService.verify(dockNo, request.getRemoteAddr());
    }
}
