package com.shyid.app.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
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

    public String status;

    /** 公开应用：所有 ACTIVE 的 ShyID 用户都可以 OAuth 登录。 */
    @TableField("open_login")
    private boolean openLogin;

    public Instant createdAt;

    public Instant updatedAt;

    public boolean isOpenLogin() {
        return openLogin;
    }

    public void setOpenLogin(boolean openLogin) {
        this.openLogin = openLogin;
    }

}


