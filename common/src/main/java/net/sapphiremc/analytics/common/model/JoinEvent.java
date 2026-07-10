package net.sapphiremc.analytics.common.model;

import java.time.Instant;
import java.util.UUID;

public record JoinEvent(
        long id,
        UUID uuid,
        String username,
        String ip,
        String virtualHost,
        String countryCode,
        String country,
        Instant joinedAt
) {
}
