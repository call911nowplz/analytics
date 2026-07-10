package net.sapphiremc.analytics.common.storage;

import net.sapphiremc.analytics.common.model.HostStats;
import net.sapphiremc.analytics.common.model.IpSummary;
import net.sapphiremc.analytics.common.model.JoinEvent;
import net.sapphiremc.analytics.common.model.PlayerOnHost;
import net.sapphiremc.analytics.common.model.PlayerOnIp;
import net.sapphiremc.analytics.common.model.PlayerSummary;
import net.sapphiremc.analytics.common.model.TimeBucket;
import net.sapphiremc.analytics.common.model.VirtualHostSummary;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface Storage extends AutoCloseable {

    void initialize();

    void recordJoin(UUID uuid, String username, String ip, String virtualHost,
                    String countryCode, String country);

    Optional<PlayerSummary> findPlayer(UUID uuid);

    Optional<PlayerSummary> findPlayerByName(String username);

    List<PlayerSummary> searchPlayers(String query, int limit);

    Optional<IpSummary> findIp(String ip);

    List<PlayerOnIp> playersForIp(String ip, int limit);

    Optional<VirtualHostSummary> findVirtualHost(String host);

    List<PlayerOnHost> playersForVirtualHost(String host, int limit);

    /**
     * Windowed stats computed directly from the joins table.
     *
     * @param host          normalized virtual host (lowercase)
     * @param sinceEpochMs  lower bound (inclusive). Use {@code 0} for all-time.
     */
    HostStats hostStatsInWindow(String host, long sinceEpochMs);

    List<PlayerOnHost> playersForVirtualHostInWindow(String host, long sinceEpochMs, int limit);

    /**
     * Aggregates join events into uniform time buckets. Buckets that contain no
     * events are omitted; callers must backfill if a dense series is required.
     */
    List<TimeBucket> joinSeriesForVirtualHost(String host, long sinceEpochMs, long bucketMillis);

    List<JoinEvent> recentJoinsForPlayer(UUID uuid, int limit);

    List<JoinEvent> recentJoinsForIp(String ip, int limit);

    List<JoinEvent> recentJoinsForVirtualHost(String host, int limit);

    /**
     * Returns linked accounts (alts) for the given player: other usernames who have
     * joined from at least one of the same client IPs.
     */
    List<PlayerSummary> linkedAccounts(UUID uuid, int limit);

    /**
     * Global counters for the landing page.
     */
    GlobalStats globalStats();

    @Override
    void close();

    record GlobalStats(long totalPlayers, long totalIps, long totalJoins, long totalHosts) {
    }
}
