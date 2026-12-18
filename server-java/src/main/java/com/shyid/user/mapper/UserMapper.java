package com.shyid.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.user.model.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface UserMapper extends BaseMapper<User> {

    @Select("SELECT * FROM users WHERE username_lower = LOWER(#{username}) LIMIT 1")
    User findByUsername(@Param("username") String username);

    @Select("SELECT * FROM users WHERE email_lower = LOWER(TRIM(#{email})) LIMIT 1")
    User findByEmail(@Param("email") String email);
}
