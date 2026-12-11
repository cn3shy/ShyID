package com.shyid.vip.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.vip.model.OutboxEvent;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface OutboxMapper extends BaseMapper<OutboxEvent> {

    /** SKIP LOCKED keeps concurrent relay instances from grabbing the same rows. */
    @Select("""
            SELECT id, event_id, aggregate_type, aggregate_id, event_type, payload,
                   status, attempts, next_retry_at, created_at, published_at
              FROM outbox_events
             WHERE status = 'PENDING'
             ORDER BY id
             LIMIT #{batch}
               FOR UPDATE SKIP LOCKED
            """)
    List<OutboxEvent> lockPendingBatch(@Param("batch") int batch);

    @Update("UPDATE outbox_events SET status = 'PUBLISHED', published_at = NOW(6) "
            + "WHERE id = #{id} AND status = 'PENDING'")
    int markPublished(@Param("id") long id);
}
