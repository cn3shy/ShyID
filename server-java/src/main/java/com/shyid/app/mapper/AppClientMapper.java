package com.shyid.app.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.app.model.AppClient;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface AppClientMapper extends BaseMapper<AppClient> {

    @Select("SELECT * FROM app_clients WHERE client_id = #{clientId} LIMIT 1")
    AppClient findByClientId(@Param("clientId") String clientId);
}
