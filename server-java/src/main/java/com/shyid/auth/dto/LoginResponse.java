package com.shyid.auth.dto;

public record LoginResponse(MeResponse user, String returnTo) {
}
