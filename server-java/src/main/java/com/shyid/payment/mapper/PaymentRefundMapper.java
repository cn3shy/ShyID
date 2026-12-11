package com.shyid.payment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.payment.model.PaymentRefund;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface PaymentRefundMapper extends BaseMapper<PaymentRefund> {

    @Select("SELECT COALESCE(SUM(amount_cents), 0) FROM payment_refunds "
            + "WHERE order_id = #{orderId} AND status IN ('SUCCESS', 'PROCESSING')")
    long sumActiveRefunded(@Param("orderId") String orderId);

    @Select("SELECT COALESCE(SUM(amount_cents), 0) FROM payment_refunds "
            + "WHERE order_id = #{orderId} AND status = 'SUCCESS'")
    long sumSucceededRefunded(@Param("orderId") String orderId);

    @Select("SELECT COUNT(*) > 0 FROM payment_refunds "
            + "WHERE order_id = #{orderId} AND status = 'PROCESSING'")
    boolean hasProcessing(@Param("orderId") String orderId);

    @Select("SELECT * FROM payment_refunds WHERE status = 'PROCESSING'")
    List<PaymentRefund> findProcessing();

    @Select("SELECT * FROM payment_refunds WHERE channel_refund_no = #{channelRefundNo}")
    PaymentRefund findByChannelRefundNo(@Param("channelRefundNo") String channelRefundNo);
}
