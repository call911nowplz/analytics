package net.sapphiremc.analytics.common.geo;

import net.sapphiremc.analytics.common.util.IpUtils;
import net.sapphiremc.analytics.common.util.Json;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * GeoIP lookups via the free ip-api.com endpoint. Results are cached in-memory and
 * never blocks the calling thread &mdash; callers receive results through the supplied
 * callback once the lookup completes.
 *
 * <p>ip-api.com is rate-limited to 45 requests/minute per source IP. Private and loopback
 * addresses short-circuit to {@link GeoResult#UNKNOWN}.
 */
public final class GeoIpService {

    private static final Logger LOGGER = Logger.getLogger(GeoIpService.class.getName());
    private static final Duration CACHE_TTL = Duration.ofDays(7);

    private final HttpClient http;
    private final boolean enabled;
    private final Map<String, CachedEntry> cache = new ConcurrentHashMap<>();

    public GeoIpService(boolean enabled) {
        this.enabled = enabled;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public void lookup(String ip, Consumer<GeoResult> callback) {
        if (!enabled || ip == null || ip.isBlank() || IpUtils.isPrivateOrLoopback(ip)) {
            callback.accept(GeoResult.UNKNOWN);
            return;
        }

        CachedEntry cached = cache.get(ip);
        if (cached != null && !cached.isExpired()) {
            callback.accept(cached.result);
            return;
        }

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://ip-api.com/json/" + ip + "?fields=status,country,countryCode"))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();

        http.sendAsync(req, HttpResponse.BodyHandlers.ofString())
                .thenAccept(resp -> {
                    GeoResult result = GeoResult.UNKNOWN;
                    if (resp.statusCode() == 200) {
                        Map<String, Object> body = Json.parseObject(resp.body());
                        if ("success".equals(body.get("status"))) {
                            String cc = (String) body.get("countryCode");
                            String name = (String) body.get("country");
                            result = new GeoResult(cc, name);
                        }
                    }
                    cache.put(ip, new CachedEntry(result, Instant.now().plus(CACHE_TTL)));
                    callback.accept(result);
                })
                .exceptionally(err -> {
                    LOGGER.log(Level.FINE, "GeoIP lookup failed for " + ip, err);
                    callback.accept(GeoResult.UNKNOWN);
                    return null;
                });
    }

    private record CachedEntry(GeoResult result, Instant expiresAt) {
        boolean isExpired() { return Instant.now().isAfter(expiresAt); }
    }
}
