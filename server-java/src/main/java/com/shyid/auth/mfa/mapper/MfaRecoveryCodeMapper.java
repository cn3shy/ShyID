package com.shyid.auth.mfa.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.auth.mfa.model.MfaRecoveryCode;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface MfaRecoveryCodeMapper extends BaseMapper<MfaRecoveryCode> {

    /** Single-use: the update only matches when the code has never been used. */
    @Update("""
            UPDATE mfa_recovery_codes
               SET used_at = NOW(6)
             WHERE user_id = #{userId} AND code_hash = #{codeHash} AND used_at IS NULL
            """)
    int markUsed(@Param("userId") String userId, @Param("codeHash") String codeHash);
}
