package net.sapphiremc.analytics.common.model;

import java.time.Instant;

public record VirtualHostSummary(
        String host,
        Instant firstSeen,
        Instant lastSeen,
        long totalJoins,
        long uniquePlayers
) {
}
