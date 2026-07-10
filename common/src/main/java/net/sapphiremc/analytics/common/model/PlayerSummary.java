package net.sapphiremc.analytics.common.model;

import java.time.Instant;
import java.util.UUID;

public record PlayerSummary(
        UUID uuid,
        String username,
        Instant firstSeen,
        Instant lastSeen,
        long totalJoins,
        long uniqueIps,
        String lastCountryCode,
        String lastCountry
) {
}
