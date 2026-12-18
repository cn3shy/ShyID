package com.shyid.app.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.app.model.AppClientSecret;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;
import java.util.List;

@Mapper
public interface AppClientSecretMapper extends BaseMapper<AppClientSecret> {

    @Select("""
            SELECT * FROM app_client_secrets
             WHERE client_id = #{clientId}
               AND status IN ('ACTIVE', 'GRACE')
               AND (expires_at IS NULL OR expires_at > #{now})
             ORDER BY created_at DESC
            """)
    List<AppClientSecret> findUsable(@Param("clientId") String clientId,
                                     @Param("now") Instant now);

    @Select("""
            SELECT COUNT(*) FROM app_client_secrets
             WHERE client_id = #{clientId}
               AND status = 'GRACE'
               AND expires_at > #{now}
            """)
    long countActiveGrace(@Param("clientId") String clientId, @Param("now") Instant now);

    @Update("""
            UPDATE app_client_secrets
               SET status = 'GRACE',
                   expires_at = #{expiresAt}
             WHERE client_id = #{clientId}
               AND status = 'ACTIVE'
            """)
    int markActiveGrace(@Param("clientId") String clientId,
                        @Param("expiresAt") Instant expiresAt);

    @Update("""
            UPDATE app_client_secrets
               SET status = 'RETIRED', retired_at = #{now}
             WHERE status = 'GRACE'
               AND expires_at IS NOT NULL
               AND expires_at <= #{now}
            """)
    int retireExpired(@Param("now") Instant now);

    @Update("""
            UPDATE app_client_secrets
               SET status = 'RETIRED', retired_at = #{now}
             WHERE client_id = #{clientId}
               AND status IN ('ACTIVE', 'GRACE')
            """)
    int retireAll(@Param("clientId") String clientId, @Param("now") Instant now);
}
