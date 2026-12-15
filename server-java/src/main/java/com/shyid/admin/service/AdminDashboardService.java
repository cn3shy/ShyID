package com.shyid.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.shyid.admin.dto.DashboardResponse;
import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.model.App;
import com.shyid.user.mapper.UserMapper;
import org.springframework.stereotype.Service;

@Service
public class AdminDashboardService {

    private final UserMapper userMapper;
    private final AppMapper appMapper;
    private final AppClientMapper appClientMapper;

    public AdminDashboardService(UserMapper userMapper, AppMapper appMapper,
                                 AppClientMapper appClientMapper) {
        this.userMapper = userMapper;
        this.appMapper = appMapper;
        this.appClientMapper = appClientMapper;
    }

    public DashboardResponse summary() {
        return new DashboardResponse(
                count(userMapper.selectCount(null)),
                count(appMapper.selectCount(new QueryWrapper<App>()
                        .eq("status", "ACTIVE"))),
                count(appClientMapper.selectCount(null)));
    }

    private long count(Long value) {
        return value == null ? 0 : value;
    }
}
