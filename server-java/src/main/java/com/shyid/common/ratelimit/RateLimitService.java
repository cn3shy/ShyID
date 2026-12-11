package com.shyid.common.ratelimit;

import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

/**
 * Generic fixed-window rate limiter backed by rate_limit_counters. This is the
 * database implementation; the same table stays as the Redis-outage fallback
 * once the Redis sliding window lands. Used for public endpoints (dock
 * verification by IP) and internal API (per client).
 */
@Service
public class RateLimitService {

    private final JdbcTemplate jdbcTemplate;

    public RateLimitService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** Returns true when the call is allowed; also increments the counter. */
    public boolean tryAcquire(String scope, String identity, int limit, Duration window) {
        Instant now = Instant.now();
        Instant windowStart = Instant.ofEpochSecond(now.getEpochSecond()
                - (now.getEpochSecond() % window.toSeconds()));
        Timestamp timestamp = Timestamp.from(now);
        try {
            jdbcTemplate.update(
                    "INSERT INTO rate_limit_counters (counter_key, window_start, counter, updated_at) "
                            + "VALUES (?, ?, 1, ?) "
                            + "ON DUPLICATE KEY UPDATE counter = counter + 1, updated_at = ?",
                    scope + "\n" + identity, Timestamp.from(windowStart), timestamp, timestamp);
            Integer counter = jdbcTemplate.queryForObject(
                    "SELECT counter FROM rate_limit_counters "
                            + "WHERE counter_key = ? AND window_start = ?",
                    Integer.class, scope + "\n" + identity, Timestamp.from(windowStart));
            return counter == null || counter <= limit;
        } catch (DataAccessException ex) {
            // Fail open: rate limiting must not take down the endpoint.
            return true;
        }
    }
}
