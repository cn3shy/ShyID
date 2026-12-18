package com.shyid.account.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.account.model.AccountActionToken;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;

@Mapper
public interface AccountActionTokenMapper extends BaseMapper<AccountActionToken> {

    @Select("SELECT * FROM account_action_tokens WHERE token_hash = #{hash} LIMIT 1")
    AccountActionToken findByHash(@Param("hash") String hash);

    @Update("""
            UPDATE account_action_tokens
               SET consumed_at = #{now}
             WHERE id = #{id}
               AND consumed_at IS NULL
               AND expires_at > #{now}
            """)
    int consume(@Param("id") long id, @Param("now") Instant now);

    @Update("""
            UPDATE account_action_tokens
               SET expires_at = #{now}
             WHERE user_id = #{userId}
               AND purpose = #{purpose}
               AND consumed_at IS NULL
               AND expires_at > #{now}
            """)
    int expirePending(@Param("userId") String userId, @Param("purpose") String purpose,
                      @Param("now") Instant now);

    @Update("""
            DELETE FROM account_action_tokens
             WHERE created_at < #{before}
            """)
    int deleteOlderThan(@Param("before") Instant before);
}
