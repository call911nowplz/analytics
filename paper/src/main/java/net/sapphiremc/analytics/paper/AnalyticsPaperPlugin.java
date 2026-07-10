package net.sapphiremc.analytics.paper;

import net.sapphiremc.analytics.common.AnalyticsService;
import net.sapphiremc.analytics.common.config.AnalyticsConfig;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.util.UUID;

public final class AnalyticsPaperPlugin extends JavaPlugin {

    private AnalyticsService service;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        AnalyticsConfig cfg = readConfig();

        service = new AnalyticsService(cfg, getLogger());
        try {
            service.start();
        } catch (RuntimeException ex) {
            getLogger().severe("Failed to start Analytics: " + ex.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getServer().getPluginManager().registerEvents(new PaperJoinListener(service), this);
    }

    @Override
    public void onDisable() {
        if (service != null) service.stop();
    }

    private AnalyticsConfig readConfig() {
        FileConfiguration c = getConfig();
        AnalyticsConfig cfg = new AnalyticsConfig();

        cfg.serverName(c.getString("server-name", "Minecraft Server"));
        cfg.databaseFile(Path.of(getDataFolder().getAbsolutePath(),
                c.getString("database.file", "analytics.db")));

        cfg.webEnabled(c.getBoolean("web.enabled", true));
        cfg.webBind(c.getString("web.bind", "0.0.0.0"));
        cfg.webPort(c.getInt("web.port", 8475));
        cfg.webPublicBaseUrl(c.getString("web.public-base-url", ""));

        cfg.geoIpEnabled(c.getBoolean("geoip.enabled", true));

        cfg.discordWebhookUrl(c.getString("discord.webhook-url", ""));
        cfg.altThreshold(c.getInt("discord.alt-threshold", 1));

        String token = c.getString("admin.token", "");
        if (token == null || token.isBlank()) {
            token = UUID.randomUUID().toString().replace("-", "");
            c.set("admin.token", token);
            saveConfig();
            getLogger().info("Generated admin token. Use /analytics token to view it.");
        }
        cfg.adminToken(token);

        cfg.searchLimit(c.getInt("search.limit", 25));
        return cfg;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("analytics.admin")) {
            sender.sendMessage("§cYou do not have permission.");
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage("§7Usage: /" + label + " <token|stats|reload>");
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "token" -> sender.sendMessage("§eAdmin token: §f" + service.config().adminToken());
            case "stats" -> {
                var s = service.storage().globalStats();
                sender.sendMessage("§7Players: §f" + s.totalPlayers()
                        + " §7IPs: §f" + s.totalIps()
                        + " §7Joins: §f" + s.totalJoins());
            }
            case "reload" -> {
                reloadConfig();
                sender.sendMessage("§aConfig reloaded. Restart the server to apply web/port changes.");
            }
            default -> sender.sendMessage("§7Usage: /" + label + " <token|stats|reload>");
        }
        return true;
    }
}
