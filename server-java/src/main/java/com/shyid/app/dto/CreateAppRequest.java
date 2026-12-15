package com.shyid.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateAppRequest(
        @Size(min = 3, max = 32)
        @Pattern(regexp = "^[a-z0-9-]+$", message = "应用 ID 只能包含小写字母、数字和 -")
        String id,
        @NotBlank @Size(max = 64) String name,
        @Size(max = 512) String description,
        @Size(max = 512) String logoUrl,
        @Size(max = 512) String homepageUrl,
        @Pattern(regexp = "ALL|APP", message = "身份范围只能是 ALL 或 APP")
        String identityScopeMode,
        @Size(max = 32) String identityScopeAppId
) {
}
