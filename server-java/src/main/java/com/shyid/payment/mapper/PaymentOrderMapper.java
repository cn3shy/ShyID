package com.shyid.payment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.payment.model.PaymentOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.Instant;
import java.util.List;

@Mapper
public interface PaymentOrderMapper extends BaseMapper<PaymentOrder> {

    @Select("""
            SELECT id, order_no, user_id, plan_id, amount_cents, currency, channel,
                   channel_trade_no, status, paid_at, created_at, updated_at
              FROM payment_orders
             WHERE id = #{id}
               FOR UPDATE
            """)
    PaymentOrder lockById(@Param("id") String id);

    @Select("SELECT * FROM payment_orders WHERE order_no = #{orderNo}")
    PaymentOrder findByOrderNo(@Param("orderNo") String orderNo);

    @Select("""
            SELECT * FROM payment_orders
             WHERE status = 'CREATED' AND created_at <= #{threshold}
            """)
    List<PaymentOrder> findStaleCreated(@Param("threshold") Instant threshold);
}
