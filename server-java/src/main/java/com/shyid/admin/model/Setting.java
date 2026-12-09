package com.shyid.admin.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

@TableName("settings")
public class Setting {

    @TableId(value = "`key`", type = IdType.INPUT)
    public String key;

    public String value;

    public String updatedBy;

    public Instant updatedAt;
}
