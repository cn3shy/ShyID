package com.shyid.app.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

@TableName("app_clients")
public class AppClient {

    @TableId(type = IdType.AUTO)
    public Long id;

    @TableField("app_id")
    public String appId;

    @TableField("client_id")
    public String clientId;

    public String kind;

    public boolean enabled;

    @TableField("device_flow_enabled")
    public boolean deviceFlowEnabled;

    @TableField("require_mfa")
    public boolean requireMfa;

    @TableField("backchannel_logout_uri")
    public String backchannelLogoutUri;

    public String audience;

    @TableField("archived_at")
    public Instant archivedAt;

    @TableField("created_at")
    public Instant createdAt;
}
