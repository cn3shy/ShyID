package com.shyid.app.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.app.model.AppJoinRequest;
import com.shyid.app.model.JoinRequestRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface AppJoinRequestMapper extends BaseMapper<AppJoinRequest> {

    @Select("""
            SELECT *
              FROM app_join_requests
             WHERE app_id = #{appId} AND user_id = #{userId}
             LIMIT 1
            """)
    AppJoinRequest findByAppAndUser(@Param("appId") String appId,
                                    @Param("userId") String userId);

    @Select("""
            SELECT *
              FROM app_join_requests
             WHERE id = #{id}
             FOR UPDATE
            """)
    AppJoinRequest findByIdForUpdate(@Param("id") long id);

    @Select("""
            SELECT r.id, r.app_id, r.user_id, u.username, u.display_name,
                   CASE WHEN u.avatar_data IS NULL THEN NULL
                        ELSE CONCAT('/api/v1/avatars/', u.id)
                   END AS avatar_url,
                   r.note, r.status, r.created_at, r.reviewed_at
              FROM app_join_requests r
              JOIN users u ON u.id = r.user_id
             WHERE r.app_id = #{appId} AND r.status = 'PENDING'
             ORDER BY r.created_at ASC
            """)
    List<JoinRequestRow> listPendingByAppId(@Param("appId") String appId);

    @Select("""
            SELECT r.id, r.app_id, r.user_id, u.username, u.display_name,
                   CASE WHEN u.avatar_data IS NULL THEN NULL
                        ELSE CONCAT('/api/v1/avatars/', u.id)
                   END AS avatar_url,
                   r.note, r.status, r.created_at, r.reviewed_at
              FROM app_join_requests r
              JOIN users u ON u.id = r.user_id
             WHERE r.id = #{id}
             LIMIT 1
            """)
    JoinRequestRow findRowById(@Param("id") long id);
}
