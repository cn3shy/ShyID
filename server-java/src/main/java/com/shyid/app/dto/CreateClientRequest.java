package com.shyid.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CreateClientRequest(
        @NotBlank @Size(max = 200) String clientName,
        @Pattern(regexp = "WEB|PUBLIC|SERVICE", message = "客户端类型不正确") String kind,
        List<@Size(max = 512) String> redirectUris,
        List<@Size(max = 100) String> scopes
) {
}
