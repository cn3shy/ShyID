package com.shyid.app.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

@TableName("apps")
public class App {

    @TableId(type = IdType.INPUT)
    public String id;

    public String name;

    public String description;

    public String logoUrl;

    public String homepageUrl;

    public String ownerUserId;

    public String identityScopeAppId;

    public String status;

    public Instant createdAt;

    public Instant updatedAt;
}
