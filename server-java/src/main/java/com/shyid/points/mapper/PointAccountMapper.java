package com.shyid.points.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.points.model.PointAccount;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface PointAccountMapper extends BaseMapper<PointAccount> {

    /** Pessimistic lock; call inside a transaction before any balance update. */
    @Select("SELECT user_id, balance, updated_at FROM point_accounts "
            + "WHERE user_id = #{userId} FOR UPDATE")
    PointAccount lockByUser(@Param("userId") String userId);
}
