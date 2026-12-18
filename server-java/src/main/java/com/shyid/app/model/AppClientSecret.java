package com.shyid.app.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

@TableName("app_client_secrets")
public class AppClientSecret {

    @TableId(type = IdType.AUTO)
    public Long id;

    @TableField("client_id")
    public String clientId;

    @TableField("secret_hash")
    public String secretHash;

    public String status;

    @TableField("created_at")
    public Instant createdAt;

    @TableField("expires_at")
    public Instant expiresAt;

    @TableField("retired_at")
    public Instant retiredAt;
}
