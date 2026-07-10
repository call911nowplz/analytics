package net.sapphiremc.analytics.common.model;

import java.time.Instant;
import java.util.UUID;

public record PlayerOnIp(
        UUID uuid,
        String username,
        Instant firstSeen,
        Instant lastSeen,
        long joinsFromIp
) {
}
