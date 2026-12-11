package com.shyid.vip.dto;

import java.util.List;

/** /me/entitlements: plan benefits plus per-app roles the plan grants. */
public record EntitlementsResponse(VipStatusResponse vip, List<AppEntitlement> apps) {

    public record AppEntitlement(String appId, String role, String quotasJson) {
    }
}
