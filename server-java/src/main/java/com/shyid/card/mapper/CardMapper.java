package com.shyid.card.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.card.model.Card;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface CardMapper extends BaseMapper<Card> {

    @Select("SELECT * FROM cards WHERE code_hash = #{codeHash}")
    Card findByCodeHash(@Param("codeHash") String codeHash);

    @Select("SELECT * FROM cards WHERE id = #{id} FOR UPDATE")
    Card lockById(@Param("id") long id);

    @Select("SELECT status, COUNT(*) AS cnt FROM cards WHERE batch_id = #{batchId} GROUP BY status")
    java.util.List<StatusCount> countByStatus(@Param("batchId") long batchId);

    class StatusCount {
        public String status;
        public long cnt;
    }
}
