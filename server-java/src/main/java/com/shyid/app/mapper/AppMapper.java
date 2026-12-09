package com.shyid.app.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.app.model.App;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AppMapper extends BaseMapper<App> {
}
