package com.shyid.app.model;

import java.time.Instant;
import java.util.List;

/** Membership row joined with the member's ShyID username, for admin listing. */
public class MembershipRow {

    public Long id;

    public String appId;

    public String userId;

    public String status;

    public Instant createdAt;

    public String username;

    public List<String> roles;
}
