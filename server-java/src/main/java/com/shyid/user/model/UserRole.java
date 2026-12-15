package com.shyid.user.model;

public enum UserRole {
    OWNER,
    ADMIN,
    DEVELOPER,
    USER;

    public static UserRole from(String value) {
        return UserRole.valueOf(value);
    }

    public boolean isAdmin() {
        return this == OWNER || this == ADMIN;
    }

    public boolean canDevelop() {
        return isAdmin() || this == DEVELOPER;
    }
}
