package com.shyid.app.model;

import java.time.Instant;

/** Membership row joined with the member's account info, for admin listing. */
public class MembershipRow {

    public Long id;

    public String appId;

    public String userId;

    public String role;

    public String status;

    public String source;

    public Instant expiresAt;

    public Instant createdAt;

    public String username;

    public String displayName;

    public String avatarUrl;
}
