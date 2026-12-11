package com.shyid.integration.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

/** Persistence entity for aggregate usage events (S2). */
@TableName("app_usage_events")
public class InternalUsageEvent {

    @TableId(value = "id", type = IdType.AUTO)
    public Long id;

    @TableField("app_id")
    public String appId;

    @TableField("user_id")
    public String userId;

    @TableField("event_type")
    public String eventType;

    @TableField("quantity")
    public Long quantity;

    @TableField("unit")
    public String unit;

    @TableField("metadata")
    public String metadata;

    @TableField("idempotency_key")
    public String idempotencyKey;

    @TableField("occurred_at")
    public Instant occurredAt;

    @TableField("created_at")
    public Instant createdAt;
}
