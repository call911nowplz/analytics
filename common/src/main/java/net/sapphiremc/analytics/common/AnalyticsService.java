package net.sapphiremc.analytics.common;

import net.sapphiremc.analytics.common.config.AnalyticsConfig;
import net.sapphiremc.analytics.common.discord.DiscordNotifier;
import net.sapphiremc.analytics.common.geo.GeoIpService;
import net.sapphiremc.analytics.common.model.PlayerSummary;
import net.sapphiremc.analytics.common.storage.SqliteStorage;
import net.sapphiremc.analytics.common.storage.Storage;
import net.sapphiremc.analytics.common.util.IpUtils;
import net.sapphiremc.analytics.common.web.WebServer;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Platform-agnostic orchestrator. Platforms (Paper / Velocity) construct this with a
 * config + logger, then forward join events via {@link #handleJoin(UUID, String, String)}.
 */
public final class AnalyticsService {

    private final AnalyticsConfig config;
    private final Logger logger;

    private Storage storage;
    private GeoIpService geo;
    private DiscordNotifier discord;
    private WebServer web;
    private ExecutorService worker;

    public AnalyticsService(AnalyticsConfig config, Logger logger) {
        this.config = config;
        this.logger = logger;
    }

    public void start() {
        this.worker = Executors.newSingleThreadExecutor(named("Analytics-Worker"));

        this.storage = new SqliteStorage(config.databaseFile());
        this.storage.initialize();

        this.geo = new GeoIpService(config.geoIpEnabled());
        this.discord = new DiscordNotifier(config.discordWebhookUrl(), config.serverName());

        if (config.webEnabled()) {
            this.web = new WebServer(config, storage, logger);
            try {
                this.web.start();
                logger.info("Analytics web server listening on "
                        + config.webBind() + ":" + config.webPort());
            } catch (Exception ex) {
                logger.log(Level.WARNING, "Failed to start web server", ex);
                this.web = null;
            }
        }
    }

    public void stop() {
        if (web != null) {
            try { web.stop(); } catch (Exception ignored) { }
        }
        if (storage != null) {
            try { storage.close(); } catch (Exception ignored) { }
        }
        if (worker != null) {
            worker.shutdown();
        }
    }

    /**
     * Records a join asynchronously. Safe to call from any thread; never blocks.
     *
     * @param virtualHost the server address the client typed to connect (e.g.
     *                    {@code "jonny.sapphiremc.net"}); may be {@code null} if the
     *                    platform did not expose it.
     */
    public void handleJoin(UUID uuid, String username, String ip, String virtualHost) {
        if (uuid == null || username == null || ip == null || ip.isBlank()) return;

        String normalizedHost = IpUtils.normalizeHost(virtualHost);

        geo.lookup(ip, geoResult -> worker.execute(() -> {
            try {
                storage.recordJoin(uuid, username, ip, normalizedHost,
                        geoResult.countryCode(), geoResult.country());

                if (discord.enabled() && config.altThreshold() > 0) {
                    PlayerSummary self = storage.findPlayer(uuid).orElse(null);
                    if (self != null) {
                        List<PlayerSummary> linked = storage.linkedAccounts(uuid, 10);
                        if (linked.size() >= config.altThreshold()) {
                            discord.onAltDetected(self, ip, geoResult.country(), linked);
                        }
                    }
                }
            } catch (Exception ex) {
                logger.log(Level.WARNING, "Failed to record join for " + username, ex);
            }
        }));
    }

    public Storage storage() { return storage; }

    public AnalyticsConfig config() { return config; }

    private static ThreadFactory named(String name) {
        AtomicInteger n = new AtomicInteger();
        return r -> {
            Thread t = new Thread(r, name + "-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        };
    }
}
