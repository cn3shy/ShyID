package com.shyid.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Admin adds a membership. 请求体仅用于白名单，不设置应用身份。 */
public record CreateMembershipRequest(
        @NotBlank @Size(max = 36) String userId,
        String roles
) {
}


