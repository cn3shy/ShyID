package com.shyid.app.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.app.model.AppMembership;
import com.shyid.app.model.MembershipRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface AppMembershipMapper extends BaseMapper<AppMembership> {

    @Select("""
            SELECT m.id, m.app_id, m.user_id, m.role, m.status, m.created_at,
                   u.username, u.display_name, u.avatar_url
              FROM app_memberships m
              JOIN users u ON u.id = m.user_id
             WHERE m.app_id = #{appId}
             ORDER BY m.created_at DESC
            """)
    List<MembershipRow> listWithUsers(@Param("appId") String appId);

    @Select("""
            SELECT *
              FROM app_memberships
             WHERE app_id = #{appId} AND user_id = #{userId}
             LIMIT 1
            """)
    AppMembership findByAppAndUser(@Param("appId") String appId,
                                   @Param("userId") String userId);
}
