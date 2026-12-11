package com.shyid.points.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

/**
 * Immutable ledger entry. app_id null means a platform-originated transaction
 * (signup, checkin, admin adjust); idem_scope is a generated column that makes
 * the idempotency key unique per app (empty string = platform scope).
 */
@TableName("point_transactions")
public class PointTransaction {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @TableField("user_id")
    private String userId;

    @TableField("app_id")
    private String appId;

    /** Positive = credit, negative = debit. */
    @TableField("delta")
    private long delta;

    /** EARN / SPEND / REFUND / ADJUST / EXPIRE */
    @TableField("type")
    private String type;

    /** SIGNUP / CHECKIN / ADMIN / APP / CARD / VIP_MULTIPLIER */
    @TableField("source")
    private String source;

    @TableField("ref_type")
    private String refType;

    @TableField("ref_id")
    private String refId;

    @TableField("idempotency_key")
    private String idempotencyKey;

    @TableField("note")
    private String note;

    @TableField("balance_after")
    private long balanceAfter;

    @TableField("meta")
    private String meta;

    @TableField("created_at")
    private Instant createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getAppId() {
        return appId;
    }

    public void setAppId(String appId) {
        this.appId = appId;
    }

    public long getDelta() {
        return delta;
    }

    public void setDelta(long delta) {
        this.delta = delta;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getRefType() {
        return refType;
    }

    public void setRefType(String refType) {
        this.refType = refType;
    }

    public String getRefId() {
        return refId;
    }

    public void setRefId(String refId) {
        this.refId = refId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public long getBalanceAfter() {
        return balanceAfter;
    }

    public void setBalanceAfter(long balanceAfter) {
        this.balanceAfter = balanceAfter;
    }

    public String getMeta() {
        return meta;
    }

    public void setMeta(String meta) {
        this.meta = meta;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
