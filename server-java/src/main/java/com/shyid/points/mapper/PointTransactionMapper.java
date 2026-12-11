package com.shyid.points.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.points.model.PointTransaction;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.sql.Timestamp;
import java.util.List;

@Mapper
public interface PointTransactionMapper extends BaseMapper<PointTransaction> {

    @Select("""
            SELECT id, user_id, app_id, delta, type, source, ref_type, ref_id,
                   idempotency_key, note, balance_after, meta, created_at
              FROM point_transactions
             WHERE idem_scope = IFNULL(#{appId}, '') AND idempotency_key = #{idempotencyKey}
            """)
    PointTransaction findByIdemKey(@Param("appId") String appId,
                                   @Param("idempotencyKey") String idempotencyKey);

    @Select("""
            SELECT id, user_id, app_id, delta, type, source, ref_type, ref_id,
                   idempotency_key, note, balance_after, meta, created_at
              FROM point_transactions
             WHERE id = #{id}
               FOR UPDATE
            """)
    PointTransaction lockById(@Param("id") long id);

    /** Locked refund total of one original APP spend (design 6.2). */
    @Select("SELECT COALESCE(SUM(-delta), 0) FROM point_transactions "
            + "WHERE user_id = #{userId} AND type = 'REFUND' AND ref_type = 'APP' "
            + "AND ref_id = #{originalId} FOR UPDATE")
    long sumRefundedLocked(@Param("userId") String userId,
                           @Param("originalId") String originalId);

    @Select("SELECT COALESCE(SUM(-delta), 0) FROM point_transactions "
            + "WHERE app_id = #{appId} AND user_id = #{userId} AND type = 'SPEND' "
            + "AND created_at >= #{since}")
    long sumSpentSince(@Param("appId") String appId,
                       @Param("userId") String userId,
                       @Param("since") Timestamp since);

    @Select("""
            SELECT a.user_id AS user_id, a.balance AS balance,
                   COALESCE(t.ledger, 0) AS ledger
              FROM point_accounts a
              LEFT JOIN (
                  SELECT user_id, SUM(delta) AS ledger FROM point_transactions GROUP BY user_id
              ) t ON t.user_id = a.user_id
            """)
    List<ReconcileRow> reconcileRows();

    class ReconcileRow {
        public String userId;
        public long balance;
        public long ledger;
    }
}
