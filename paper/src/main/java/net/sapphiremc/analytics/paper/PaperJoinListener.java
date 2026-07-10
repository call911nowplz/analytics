package net.sapphiremc.analytics.paper;

import net.sapphiremc.analytics.common.AnalyticsService;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.net.InetSocketAddress;

public final class PaperJoinListener implements Listener {

    private final AnalyticsService service;

    public PaperJoinListener(AnalyticsService service) {
        this.service = service;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onJoin(PlayerJoinEvent event) {
        var player = event.getPlayer();
        InetSocketAddress address = player.getAddress();
        if (address == null || address.getAddress() == null) return;

        String ip = address.getAddress().getHostAddress();

        String virtualHost = null;
        try {
            InetSocketAddress vh = player.getVirtualHost();
            if (vh != null) virtualHost = vh.getHostString();
        } catch (Throwable ignored) {
            // Older Paper builds may not expose Player#getVirtualHost().
        }

        service.handleJoin(player.getUniqueId(), player.getName(), ip, virtualHost);
    }
}
