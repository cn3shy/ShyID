package com.shyid.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Admin adds a membership. roles 可省略，默认 USER。 */
public record CreateMembershipRequest(
        @NotBlank @Size(max = 36) String userId,
        @Size(max = 4) List<@Size(max = 16) String> roles
) {
}


