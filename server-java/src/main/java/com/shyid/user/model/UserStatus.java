package com.shyid.user.model;

public enum UserStatus {
    ACTIVE,
    DISABLED,
    DELETED;

    public static UserStatus from(String value) {
        return UserStatus.valueOf(value);
    }

    public boolean isActive() {
        return this == ACTIVE;
    }
}
