package com.shyid.auth.mfa.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.auth.mfa.model.UserMfa;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserMfaMapper extends BaseMapper<UserMfa> {
}
