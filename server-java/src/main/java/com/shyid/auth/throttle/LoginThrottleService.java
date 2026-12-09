package com.shyid.auth.throttle;

import com.shyid.common.crypto.HashUtil;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

/**
 * IP + username login throttle. This is the database implementation used until
 * the Redis sliding-window implementation (S1-M1-10) is wired in; the same
 * table is the documented Redis-outage fallback.
 */
@Service
public class LoginThrottleService {

    private static final int MAX_FAILURES = 5;
    private static final Duration WINDOW = Duration.ofMinutes(15);

    private final JdbcTemplate jdbcTemplate;

    public LoginThrottleService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public boolean isLocked(String ip, String username) {
        Instant window = windowStart(Instant.now());
        Integer counter = jdbcTemplate.query(
                "SELECT counter FROM rate_limit_counters WHERE counter_key = ? AND window_start = ?",
                rs -> rs.next() ? rs.getInt(1) : null,
                key(ip, username), Timestamp.from(window));
        return counter != null && counter >= MAX_FAILURES;
    }

    public void recordFailure(String ip, String username) {
        Instant now = Instant.now();
        Instant window = windowStart(now);
        Timestamp timestamp = Timestamp.from(now);
        jdbcTemplate.update("""
                        INSERT INTO rate_limit_counters (counter_key, window_start, counter, updated_at)
                        VALUES (?, ?, 1, ?)
                        ON DUPLICATE KEY UPDATE counter = counter + 1, updated_at = ?
                        """,
                key(ip, username), Timestamp.from(window), timestamp, timestamp);
    }

    public void reset(String ip, String username) {
        jdbcTemplate.update(
                "DELETE FROM rate_limit_counters WHERE counter_key = ? AND window_start = ?",
                key(ip, username), Timestamp.from(windowStart(Instant.now())));
    }

    private String key(String ip, String username) {
        return HashUtil.sha256Hex("login\n" + ip + "\n" + username.toLowerCase(Locale.ROOT));
    }

    private Instant windowStart(Instant now) {
        long seconds = now.getEpochSecond();
        return Instant.ofEpochSecond(seconds - (seconds % WINDOW.toSeconds()));
    }
}
