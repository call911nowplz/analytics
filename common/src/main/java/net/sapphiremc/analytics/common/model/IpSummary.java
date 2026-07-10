package net.sapphiremc.analytics.common.model;

import java.time.Instant;

public record IpSummary(
        String ip,
        String countryCode,
        String country,
        Instant firstSeen,
        Instant lastSeen,
        long totalJoins,
        long uniquePlayers
) {
}
