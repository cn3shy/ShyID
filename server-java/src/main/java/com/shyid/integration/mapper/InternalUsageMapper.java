package com.shyid.integration.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.integration.model.InternalUsageEvent;
import com.shyid.integration.model.InternalUsageSummaryRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.sql.Timestamp;
import java.util.List;

@Mapper
public interface InternalUsageMapper extends BaseMapper<InternalUsageEvent> {

    @Select("""
            SELECT id, app_id, user_id, event_type, quantity, unit, metadata,
                   idempotency_key, occurred_at, created_at
              FROM app_usage_events
             WHERE app_id = #{appId} AND idempotency_key = #{idempotencyKey}
            """)
    InternalUsageEvent findExisting(@Param("appId") String appId,
                                    @Param("idempotencyKey") String idempotencyKey);

    @Select("""
            <script>
            SELECT event_type, COUNT(*) AS event_count,
                   COALESCE(SUM(quantity), 0) AS sum_quantity
              FROM app_usage_events
             WHERE app_id = #{appId}
               AND occurred_at &gt;= #{from}
               AND occurred_at &lt; #{to}
               <if test="eventType != null and eventType != ''">
                 AND event_type = #{eventType}
               </if>
             GROUP BY event_type
             ORDER BY event_count DESC
            </script>
            """)
    List<InternalUsageSummaryRow> summarize(@Param("appId") String appId,
                                            @Param("from") Timestamp from,
                                            @Param("to") Timestamp to,
                                            @Param("eventType") String eventType);
}
