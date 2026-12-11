package com.shyid.points.job;

import com.shyid.common.audit.AuditService;
import com.shyid.points.mapper.PointTransactionMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Balance-vs-ledger reconciliation (design 6.4). The cache (point_accounts)
 * must always equal the ledger sum; mismatches are audited and alarmed, never
 * auto-fixed — repairs are manual and audited.
 */
@Component
public class PointsReconcileJob {

    private static final Logger log = LoggerFactory.getLogger(PointsReconcileJob.class);

    private final PointTransactionMapper transactionMapper;
    private final AuditService auditService;

    public PointsReconcileJob(PointTransactionMapper transactionMapper,
                              AuditService auditService) {
        this.transactionMapper = transactionMapper;
        this.auditService = auditService;
    }

    @Scheduled(initialDelay = 300_000, fixedDelay = 6 * 3_600_000)
    public void reconcile() {
        var rows = transactionMapper.reconcileRows();
        int mismatches = 0;
        for (var row : rows) {
            if (row.balance != row.ledger) {
                mismatches++;
                log.error("Points reconcile mismatch userId={} cached={} ledger={}",
                        row.userId, row.balance, row.ledger);
                auditService.record(null, "points.reconcile_mismatch", "USER", row.userId,
                        Map.of("cachedBalance", row.balance, "ledgerSum", row.ledger), null);
            }
        }
        log.info("Points reconciliation finished: {} accounts checked, {} mismatches",
                rows.size(), mismatches);
    }
}
