package com.shyid.admin;

import com.shyid.admin.dto.DashboardResponse;
import com.shyid.admin.service.AdminDashboardService;
import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.model.App;
import com.shyid.user.mapper.UserMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdminDashboardServiceTest {

    @Test
    void countsOnlyActiveApps() {
        UserMapper userMapper = mock(UserMapper.class);
        AppMapper appMapper = mock(AppMapper.class);
        AppClientMapper appClientMapper = mock(AppClientMapper.class);
        when(userMapper.selectCount(any())).thenReturn(2L);
        when(appMapper.selectCount(any(QueryWrapper.class))).thenReturn(1L);
        when(appClientMapper.selectCount(any())).thenReturn(3L);

        DashboardResponse response = new AdminDashboardService(
                userMapper, appMapper, appClientMapper).summary();

        assertThat(response.users()).isEqualTo(2);
        assertThat(response.apps()).isEqualTo(1);
        assertThat(response.clients()).isEqualTo(3);
    }
}
