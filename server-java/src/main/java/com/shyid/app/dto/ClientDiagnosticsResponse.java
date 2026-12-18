package com.shyid.app.dto;

import java.util.List;

public record ClientDiagnosticsResponse(
        boolean healthy,
        List<String> checks
) {
}
