package net.sapphiremc.analytics.common.model;

import java.util.Locale;

/**
 * Rolling time window for the public lookup. Values are in milliseconds.
 * {@link #ALL} represents lifetime data (no lower bound).
 */
public enum TimeWindow {
    DAY  ("day",   24L * 60 * 60 * 1000),
    WEEK ("week",   7L * 24 * 60 * 60 * 1000),
    MONTH("month", 30L * 24 * 60 * 60 * 1000),
    ALL  ("all",   Long.MAX_VALUE);

    private final String key;
    private final long millis;

    TimeWindow(String key, long millis) {
        this.key = key;
        this.millis = millis;
    }

    public String key() { return key; }

    public long millis() { return millis; }

    /** Epoch-millis lower bound for the window relative to {@code now}. */
    public long sinceEpochMillis(long now) {
        return this == ALL ? 0L : Math.max(0L, now - millis);
    }

    /**
     * Bucket size in milliseconds for time-series aggregation. Tuned to give roughly
     * 24-60 bars per window so charts stay readable.
     */
    public long bucketMillis(long firstSeenEpochMs, long nowEpochMs) {
        return switch (this) {
            case DAY -> 60L * 60 * 1000;
            case WEEK, MONTH -> 24L * 60 * 60 * 1000;
            case ALL -> {
                long range = Math.max(1L, nowEpochMs - Math.max(1L, firstSeenEpochMs));
                long perBucket = Math.max(24L * 60 * 60 * 1000, range / 60);
                yield perBucket;
            }
        };
    }

    public static TimeWindow parse(String raw, TimeWindow fallback) {
        if (raw == null) return fallback;
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (TimeWindow w : values()) {
            if (w.key.equals(norm)) return w;
        }
        return fallback;
    }
}
