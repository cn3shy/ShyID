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
        @Pattern(regexp = "FIRST_PARTY|THIRD_PARTY|SERVICE", message = "应用类型不正确")
        String type
) {
}
