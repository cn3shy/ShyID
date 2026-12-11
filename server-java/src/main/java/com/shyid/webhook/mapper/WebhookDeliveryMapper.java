package com.shyid.webhook.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.webhook.model.WebhookDelivery;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.Instant;
import java.util.List;

@Mapper
public interface WebhookDeliveryMapper extends BaseMapper<WebhookDelivery> {

    /** SKIP LOCKED for concurrent deliverers (design 5.5 retry semantics). */
    @Select("""
            SELECT id, webhook_id, event_id, event_type, payload, status, attempts,
                   next_retry_at, last_error, response_status, created_at
              FROM webhook_deliveries
             WHERE status = 'PENDING' AND next_retry_at <= #{now}
             ORDER BY id
             LIMIT #{batch}
               FOR UPDATE SKIP LOCKED
            """)
    List<WebhookDelivery> lockDue(@Param("now") Instant now, @Param("batch") int batch);
}
