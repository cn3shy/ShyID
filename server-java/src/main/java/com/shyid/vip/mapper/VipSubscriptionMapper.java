package com.shyid.vip.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.vip.model.VipSubscription;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.Instant;
import java.util.List;

@Mapper
public interface VipSubscriptionMapper extends BaseMapper<VipSubscription> {

    @Select("""
            SELECT id, user_id, plan_id, status, source, started_at, expires_at,
                   auto_renew, created_at, updated_at
              FROM user_vip_subscriptions
             WHERE user_id = #{userId} AND status = 'ACTIVE'
               FOR UPDATE
            """)
    VipSubscription lockActiveByUser(@Param("userId") String userId);

    @Select("""
            SELECT id, user_id, plan_id, status, source, started_at, expires_at,
                   auto_renew, created_at, updated_at
              FROM user_vip_subscriptions
             WHERE user_id = #{userId} AND status = 'ACTIVE'
            """)
    VipSubscription findActiveByUser(@Param("userId") String userId);

    @Select("""
            SELECT id, user_id, plan_id, status, source, started_at, expires_at,
                   auto_renew, created_at, updated_at
              FROM user_vip_subscriptions
             WHERE status = 'ACTIVE' AND expires_at <= #{now}
            """)
    List<VipSubscription> findDue(@Param("now") Instant now);
}
