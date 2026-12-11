package com.shyid.points.service;

import com.shyid.common.error.ApiException;
import com.shyid.points.mapper.PointAccountMapper;
import com.shyid.points.mapper.PointTransactionMapper;
import com.shyid.points.model.PointAccount;
import com.shyid.points.model.PointTransaction;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Transactional ledger primitives. Every balance mutation locks the account
 * row first (SELECT ... FOR UPDATE) and writes the ledger row with the
 * resulting balance in the same transaction. Callers handle idempotency
 * replays via LedgerConflictException.
 */
@Service
public class PointsLedgerService {

    private final PointAccountMapper accountMapper;
    private final PointTransactionMapper transactionMapper;

    public PointsLedgerService(PointAccountMapper accountMapper,
                               PointTransactionMapper transactionMapper) {
        this.accountMapper = accountMapper;
        this.transactionMapper = transactionMapper;
    }

    @Transactional
    public PointTransaction apply(String userId, long delta, String type, String source,
                                  String appId, String idempotencyKey,
                                  String refType, String refId, String note, String meta) {
        Instant now = Instant.now();
        PointAccount account = accountMapper.lockByUser(userId);
        if (account == null) {
            try {
                PointAccount created = new PointAccount();
                created.setUserId(userId);
                created.setBalance(0);
                created.setUpdatedAt(now);
                accountMapper.insert(created);
            } catch (DuplicateKeyException ex) {
                // lost a concurrent create; take the row lock below
            }
            account = accountMapper.lockByUser(userId);
            if (account == null) {
                throw new IllegalStateException("Point account vanished for " + userId);
            }
        }

        long newBalance = account.getBalance() + delta;
        if (newBalance < 0) {
            throw new ApiException(HttpStatus.CONFLICT, "insufficient_points",
                    "光点不足。");
        }

        account.setBalance(newBalance);
        account.setUpdatedAt(now);
        accountMapper.updateById(account);

        PointTransaction transaction = new PointTransaction();
        transaction.setUserId(userId);
        transaction.setAppId(appId);
        transaction.setDelta(delta);
        transaction.setType(type);
        transaction.setSource(source);
        transaction.setRefType(refType);
        transaction.setRefId(refId);
        transaction.setIdempotencyKey(idempotencyKey);
        transaction.setNote(note);
        transaction.setBalanceAfter(newBalance);
        transaction.setMeta(meta);
        transaction.setCreatedAt(now);
        try {
            transactionMapper.insert(transaction);
        } catch (DuplicateKeyException ex) {
            throw new LedgerConflictException();
        }
        return transaction;
    }

    /** Locks the original spend row and returns the refunded total so far. */
    @Transactional
    public RefundState refundState(String userId, long originalId) {
        PointTransaction original = transactionMapper.lockById(originalId);
        long refunded = original == null ? 0
                : transactionMapper.sumRefundedLocked(userId, String.valueOf(originalId));
        return new RefundState(original, refunded);
    }

    public record RefundState(PointTransaction original, long refunded) {
    }
}
