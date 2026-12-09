package com.shyid.app.dto;

public record MyAppResponse(
        String appId,
        String name,
        String logoUrl,
        String homepageUrl
) {
}
