package com.shyid.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.user.model.Invite;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface InviteMapper extends BaseMapper<Invite> {

    @Select("SELECT * FROM invites WHERE code_hash = #{codeHash} FOR UPDATE")
    Invite lockByCodeHash(@Param("codeHash") String codeHash);

    @Update("""
            UPDATE invites
               SET used_count = used_count + 1
             WHERE code_hash = #{codeHash}
               AND disabled = 0
               AND used_count < max_uses
               AND (expires_at IS NULL OR expires_at > UTC_TIMESTAMP(6))
            """)
    int consume(@Param("codeHash") String codeHash);
}
