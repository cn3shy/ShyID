package com.shyid.points.service;

/**
 * Thrown when a concurrent transaction committed the same idempotency key
 * first. The caller's transaction must roll back entirely (the balance update
 * would otherwise commit without its ledger row); the orchestrator then
 * replays against the winning row.
 */
class LedgerConflictException extends RuntimeException {

    LedgerConflictException() {
        super(null, null, false, false);
    }
}
