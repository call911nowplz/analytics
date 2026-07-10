package net.sapphiremc.analytics.velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import net.sapphiremc.analytics.common.AnalyticsService;
import net.sapphiremc.analytics.common.config.AnalyticsConfig;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.UUID;
import java.util.logging.Level;

@Plugin(
        id = "analytics",
        name = "Analytics",
        version = "1.0.0",
        description = "IP join tracker with public lookup page",
        authors = {"SapphireMC"}
)
public final class AnalyticsVelocityPlugin {

    private final ProxyServer proxy;
    private final Logger logger;
    private final Path dataDir;

    private AnalyticsService service;

    @Inject
    public AnalyticsVelocityPlugin(ProxyServer proxy, Logger logger, @DataDirectory Path dataDir) {
        this.proxy = proxy;
        this.logger = logger;
        this.dataDir = dataDir;
    }

    @Subscribe
    public void onInit(ProxyInitializeEvent event) {
        try {
            Files.createDirectories(dataDir);
            AnalyticsConfig cfg = loadConfig();

            service = new AnalyticsService(cfg, new JulFromSlf4j(logger));
            service.start();
        } catch (Exception ex) {
            logger.error("Failed to start Analytics", ex);
        }
    }

    @Subscribe
    public void onShutdown(ProxyShutdownEvent event) {
        if (service != null) service.stop();
    }

    @Subscribe
    public void onLogin(PostLoginEvent event) {
        if (service == null) return;
        Player player = event.getPlayer();
        SocketAddress addr = player.getRemoteAddress();
        if (!(addr instanceof InetSocketAddress isa) || isa.getAddress() == null) return;

        String ip = isa.getAddress().getHostAddress();
        String virtualHost = player.getVirtualHost()
                .map(InetSocketAddress::getHostString)
                .orElse(null);

        service.handleJoin(player.getUniqueId(), player.getUsername(), ip, virtualHost);
    }

    private AnalyticsConfig loadConfig() throws IOException {
        Path configFile = dataDir.resolve("config.properties");
        Properties props = new Properties();
        if (Files.exists(configFile)) {
            try (var in = Files.newInputStream(configFile)) {
                props.load(in);
            }
        } else {
            try (InputStream in = getClass().getResourceAsStream("/config.properties")) {
                if (in != null) Files.copy(in, configFile);
                else Files.writeString(configFile, "");
            }
            try (var in = Files.newInputStream(configFile)) {
                props.load(in);
            }
        }

        AnalyticsConfig cfg = new AnalyticsConfig();
        cfg.serverName(props.getProperty("server-name", "Minecraft Network"));
        cfg.databaseFile(dataDir.resolve(props.getProperty("database.file", "analytics.db")));

        cfg.webEnabled(Boolean.parseBoolean(props.getProperty("web.enabled", "true")));
        cfg.webBind(props.getProperty("web.bind", "0.0.0.0"));
        cfg.webPort(Integer.parseInt(props.getProperty("web.port", "8475")));
        cfg.webPublicBaseUrl(props.getProperty("web.public-base-url", ""));

        cfg.geoIpEnabled(Boolean.parseBoolean(props.getProperty("geoip.enabled", "true")));

        cfg.discordWebhookUrl(props.getProperty("discord.webhook-url", ""));
        cfg.altThreshold(Integer.parseInt(props.getProperty("discord.alt-threshold", "1")));

        String token = props.getProperty("admin.token", "");
        if (token == null || token.isBlank()) {
            token = UUID.randomUUID().toString().replace("-", "");
            props.setProperty("admin.token", token);
            try (var out = Files.newOutputStream(configFile)) {
                props.store(out, "Analytics config. Edit and restart the proxy.");
            }
            logger.info("Generated admin token (saved to config.properties).");
        }
        cfg.adminToken(token);
        cfg.searchLimit(Integer.parseInt(props.getProperty("search.limit", "25")));
        return cfg;
    }

    /**
     * Adapts SLF4J to {@code java.util.logging.Logger} so the platform-agnostic core
     * does not need to depend on SLF4J.
     */
    private static final class JulFromSlf4j extends java.util.logging.Logger {
        private final Logger slf;
        JulFromSlf4j(Logger slf) { super(slf.getName(), null); this.slf = slf; }

        @Override
        public void log(java.util.logging.LogRecord record) {
            String msg = record.getMessage();
            Throwable t = record.getThrown();
            Level level = record.getLevel();
            if (level == Level.SEVERE) { if (t != null) slf.error(msg, t); else slf.error(msg); }
            else if (level == Level.WARNING) { if (t != null) slf.warn(msg, t); else slf.warn(msg); }
            else if (level == Level.INFO) slf.info(msg);
            else if (level == Level.FINE) slf.debug(msg);
            else slf.trace(msg);
        }
    }
}
