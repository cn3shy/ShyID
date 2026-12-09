package com.shyid.app.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

@TableName("app_clients")
public class AppClient {

    @TableId(type = IdType.AUTO)
    public Long id;

    public String appId;

    public String clientId;

    public String kind;

    public boolean enabled;

    public Instant createdAt;
}
