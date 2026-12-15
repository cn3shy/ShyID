package com.shyid.app.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateAppRequest(
        @Size(min = 1, max = 64) String name,
        @Size(max = 512) String description,
        @Size(max = 512) String logoUrl,
        @Size(max = 512) String homepageUrl,
        @Pattern(regexp = "ACTIVE|DISABLED", message = "应用状态不正确") String status,
        Boolean openLogin
) {
}

