package net.sapphiremc.analytics.common.model;

import java.time.Instant;

/**
 * Aggregate stats for a virtual host within a time window. {@link #firstSeen} and
 * {@link #lastSeen} are {@code null} when the window contains no join events.
 */
public record HostStats(
        long totalJoins,
        long uniquePlayers,
        Instant firstSeen,
        Instant lastSeen
) {
    public static final HostStats EMPTY = new HostStats(0, 0, null, null);
}
