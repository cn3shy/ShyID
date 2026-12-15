package com.shyid.app.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.app.model.AppMemberRole;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface AppMemberRoleMapper extends BaseMapper<AppMemberRole> {

    @Select("""
            SELECT role
              FROM app_member_roles
             WHERE membership_id = #{membershipId}
             ORDER BY FIELD(role, 'OWNER', 'ADMIN', 'DEVELOPER', 'USER')
            """)
    List<String> findRoles(@Param("membershipId") Long membershipId);

    @Delete("DELETE FROM app_member_roles WHERE membership_id = #{membershipId}")
    int deleteByMembershipId(@Param("membershipId") Long membershipId);
}
