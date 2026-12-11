package com.shyid.webhook.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.webhook.model.AppWebhook;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface AppWebhookMapper extends BaseMapper<AppWebhook> {

    @Select("""
            <script>
            SELECT id, app_id, url, secret_cipher, events, enabled, created_at
              FROM app_webhooks
             WHERE enabled = 1
               <if test="eventType != null and eventType != ''">
                 AND FIND_IN_SET(#{eventType}, REPLACE(events, ' ', '')) > 0
               </if>
            </script>
            """)
    List<AppWebhook> findEnabledSubscribers(@Param("eventType") String eventType);
}
