package com.shyid.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Admin adds a membership with one or more fixed ShyID identities. */
public record CreateMembershipRequest(
        @NotBlank @Size(max = 36) String userId,
        @NotEmpty @Size(max = 4) List<@Size(max = 16) String> roles
) {
}
