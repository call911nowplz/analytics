package net.sapphiremc.analytics.common.model;

import java.time.Instant;
import java.util.UUID;

public record PlayerOnHost(
        UUID uuid,
        String username,
        Instant firstSeen,
        Instant lastSeen,
        long joinsFromHost
) {
}
