package net.sapphiremc.analytics.common.discord;

import net.sapphiremc.analytics.common.model.PlayerSummary;
import net.sapphiremc.analytics.common.util.Json;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Posts join / alt-detection events to a Discord webhook. All work is fire-and-forget
 * on the JDK shared HTTP executor; failures are logged but never thrown.
 */
public final class DiscordNotifier {

    private static final Logger LOGGER = Logger.getLogger(DiscordNotifier.class.getName());

    private final String webhookUrl;
    private final String serverName;
    private final HttpClient http;

    public DiscordNotifier(String webhookUrl, String serverName) {
        this.webhookUrl = webhookUrl;
        this.serverName = serverName == null ? "Analytics" : serverName;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public boolean enabled() {
        return webhookUrl != null && !webhookUrl.isBlank();
    }

    public void onAltDetected(PlayerSummary player, String ip, String country,
                              List<PlayerSummary> linked) {
        if (!enabled() || linked.isEmpty()) return;

        StringBuilder linkedList = new StringBuilder();
        for (PlayerSummary alt : linked) {
            linkedList.append("\u2022 ").append(alt.username()).append('\n');
        }

        Map<String, Object> embed = new LinkedHashMap<>();
        embed.put("title", "Possible alt account detected");
        embed.put("color", 0xE74C3C);
        embed.put("fields", List.of(
                field("Player", player.username(), true),
                field("Country", country == null ? "Unknown" : country, true),
                field("IP", ip == null ? "?" : ip, true),
                field("Linked accounts (" + linked.size() + ")", linkedList.toString(), false)
        ));
        embed.put("footer", Map.of("text", serverName));
        embed.put("timestamp", java.time.OffsetDateTime.now().toString());

        send(Map.of(
                "username", serverName + " Analytics",
                "embeds", List.of(embed)
        ));
    }

    private static Map<String, Object> field(String name, String value, boolean inline) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("value", value);
        m.put("inline", inline);
        return m;
    }

    private void send(Map<String, Object> body) {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(webhookUrl))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(Json.encode(body)))
                .build();

        http.sendAsync(req, HttpResponse.BodyHandlers.discarding())
                .exceptionally(err -> {
                    LOGGER.log(Level.FINE, "Discord webhook failed", err);
                    return null;
                });
    }
}
