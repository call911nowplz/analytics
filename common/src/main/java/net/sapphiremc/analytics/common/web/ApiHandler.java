package net.sapphiremc.analytics.common.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import net.sapphiremc.analytics.common.config.AnalyticsConfig;
import net.sapphiremc.analytics.common.model.HostStats;
import net.sapphiremc.analytics.common.model.IpSummary;
import net.sapphiremc.analytics.common.model.JoinEvent;
import net.sapphiremc.analytics.common.model.PlayerOnHost;
import net.sapphiremc.analytics.common.model.PlayerOnIp;
import net.sapphiremc.analytics.common.model.PlayerSummary;
import net.sapphiremc.analytics.common.model.TimeBucket;
import net.sapphiremc.analytics.common.model.TimeWindow;
import net.sapphiremc.analytics.common.model.VirtualHostSummary;
import net.sapphiremc.analytics.common.storage.Storage;
import net.sapphiremc.analytics.common.util.IpUtils;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Routes:
 * <ul>
 *   <li>GET {@code /api/stats}                   &mdash; public global counters + server name</li>
 *   <li>GET {@code /api/lookup?q=...}            &mdash; public lookup by IP or hostname</li>
 *   <li>GET {@code /api/player/{name}}           &mdash; public summary by username</li>
 *   <li>GET {@code /api/admin/...}               &mdash; admin variants (token-gated, exposes raw IPs)</li>
 * </ul>
 */
final class ApiHandler implements HttpHandler {

    private final AnalyticsConfig config;
    private final Storage storage;
    private final Logger logger;

    ApiHandler(AnalyticsConfig config, Storage storage, Logger logger) {
        this.config = config;
        this.storage = storage;
        this.logger = logger;
    }

    @Override
    public void handle(HttpExchange ex) throws IOException {
        try {
            if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
                HttpUtils.sendError(ex, 405, "method not allowed");
                return;
            }

            String path = ex.getRequestURI().getPath();

            if (path.equals("/api/stats")) { routeStats(ex); return; }
            if (path.equals("/api/lookup")) { routeLookup(ex); return; }
            if (path.startsWith("/api/player/")) { routePlayer(ex, path); return; }

            if (path.startsWith("/api/admin/")) {
                if (!authed(ex)) {
                    HttpUtils.sendError(ex, 401, "unauthorized");
                    return;
                }
                if (path.equals("/api/admin/search")) { routeAdminSearch(ex); return; }
                if (path.startsWith("/api/admin/player/")) { routeAdminPlayer(ex, path); return; }
                if (path.startsWith("/api/admin/ip/")) { routeAdminIp(ex, path); return; }
                if (path.startsWith("/api/admin/host/")) { routeAdminHost(ex, path); return; }
            }

            HttpUtils.sendError(ex, 404, "not found");
        } catch (Exception e) {
            logger.log(Level.WARNING, "API error", e);
            try { HttpUtils.sendError(ex, 500, "internal error"); } catch (IOException ignored) { }
        }
    }

    private boolean authed(HttpExchange ex) {
        String token = config.adminToken();
        if (token == null || token.isBlank()) return false;

        String header = ex.getRequestHeaders().getFirst("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            return constantTimeEquals(header.substring("Bearer ".length()).trim(), token);
        }
        String fromQuery = HttpUtils.queryParams(ex).get("token");
        return fromQuery != null && constantTimeEquals(fromQuery, token);
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null || a.length() != b.length()) return false;
        int r = 0;
        for (int i = 0; i < a.length(); i++) r |= a.charAt(i) ^ b.charAt(i);
        return r == 0;
    }

    private void routeStats(HttpExchange ex) throws IOException {
        Storage.GlobalStats s = storage.globalStats();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("serverName", config.serverName());
        out.put("totalPlayers", s.totalPlayers());
        out.put("totalIps", s.totalIps());
        out.put("totalJoins", s.totalJoins());
        out.put("totalHosts", s.totalHosts());
        HttpUtils.sendJson(ex, 200, out);
    }

    /**
     * Public lookup. Takes the literal host string the visitor typed (e.g.
     * {@code "jonny.sapphiremc.net"}) plus an optional {@code window=day|week|month|all}
     * filter. Returns aggregated stats, the players who joined within the window, and a
     * time-bucketed series for charting. Raw client IPs are never returned.
     */
    private void routeLookup(HttpExchange ex) throws IOException {
        Map<String, String> qp = HttpUtils.queryParams(ex);
        String q = qp.getOrDefault("q", "").trim();
        if (q.isEmpty()) { HttpUtils.sendError(ex, 400, "missing q"); return; }
        if (q.length() > 255) { HttpUtils.sendError(ex, 400, "query too long"); return; }

        TimeWindow window = TimeWindow.parse(qp.get("window"), TimeWindow.ALL);
        String host = IpUtils.normalizeHost(q);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", q);
        body.put("host", host);
        body.put("window", window.key());

        Optional<VirtualHostSummary> lifetime = host == null
                ? Optional.empty()
                : storage.findVirtualHost(host);

        if (lifetime.isEmpty()) {
            body.put("found", false);
            body.put("lifetimeJoins", 0);
            body.put("totalJoins", 0);
            body.put("uniquePlayers", 0);
            body.put("firstSeen", null);
            body.put("lastSeen", null);
            body.put("players", List.of());
            body.put("series", List.of());
            HttpUtils.sendJson(ex, 200, body);
            return;
        }

        long now = System.currentTimeMillis();
        long since = window.sinceEpochMillis(now);

        HostStats stats = storage.hostStatsInWindow(host, since);
        List<PlayerOnHost> players = storage.playersForVirtualHostInWindow(host, since, 100);

        long bucketMs = window.bucketMillis(
                lifetime.get().firstSeen().toEpochMilli(), now);
        List<TimeBucket> raw = storage.joinSeriesForVirtualHost(host, since, bucketMs);
        List<TimeBucket> series = densifySeries(raw, since, now, bucketMs, window);

        body.put("found", true);
        body.put("lifetimeJoins", lifetime.get().totalJoins());
        body.put("totalJoins", stats.totalJoins());
        body.put("uniquePlayers", stats.uniquePlayers());
        body.put("firstSeen", iso(stats.firstSeen()));
        body.put("lastSeen", iso(stats.lastSeen()));
        body.put("bucketMs", bucketMs);
        body.put("players", players.stream().map(ApiHandler::playerOnHostJson).toList());
        body.put("series", series.stream().map(ApiHandler::bucketJson).toList());

        HttpUtils.sendJson(ex, 200, body);
    }

    /**
     * Fills missing buckets in the series with zeros so the chart renders a continuous
     * timeline. For {@link TimeWindow#ALL} we anchor at the first observed bucket
     * rather than the epoch, since otherwise the chart would be 99% empty space.
     */
    private static List<TimeBucket> densifySeries(List<TimeBucket> raw,
                                                  long since,
                                                  long now,
                                                  long bucketMs,
                                                  TimeWindow window) {
        long start;
        if (window == TimeWindow.ALL) {
            if (raw.isEmpty()) return List.of();
            start = raw.get(0).bucketStartEpochMs();
        } else {
            start = (since / bucketMs) * bucketMs;
        }
        long end = (now / bucketMs) * bucketMs;

        Map<Long, TimeBucket> byStart = new LinkedHashMap<>();
        for (TimeBucket b : raw) byStart.put(b.bucketStartEpochMs(), b);

        List<TimeBucket> out = new java.util.ArrayList<>();
        for (long t = start; t <= end; t += bucketMs) {
            TimeBucket existing = byStart.get(t);
            out.add(existing != null ? existing : new TimeBucket(t, 0, 0));
            if (out.size() > 240) break;     // safety cap, shouldn't happen given bucketing
        }
        return out;
    }

    private void routePlayer(HttpExchange ex, String path) throws IOException {
        String name = path.substring("/api/player/".length());
        if (name.isBlank() || name.length() > 32) {
            HttpUtils.sendError(ex, 400, "bad username");
            return;
        }
        Optional<PlayerSummary> ps = storage.findPlayerByName(name);
        if (ps.isEmpty()) { HttpUtils.sendError(ex, 404, "not found"); return; }

        PlayerSummary p = ps.get();
        Map<String, Object> body = playerJson(p, /* includeIps */ false);
        body.put("linkedAccountsCount", storage.linkedAccounts(p.uuid(), 1000).size());
        HttpUtils.sendJson(ex, 200, body);
    }

    // ------- admin -------

    private void routeAdminSearch(HttpExchange ex) throws IOException {
        String q = HttpUtils.queryParams(ex).getOrDefault("q", "").trim();
        if (q.isEmpty()) { HttpUtils.sendError(ex, 400, "missing q"); return; }
        List<PlayerSummary> results = storage.searchPlayers(q, config.searchLimit());
        List<Map<String, Object>> body = results.stream()
                .map(p -> playerJson(p, false))
                .toList();
        HttpUtils.sendJson(ex, 200, Map.of("results", body));
    }

    private void routeAdminPlayer(HttpExchange ex, String path) throws IOException {
        String key = path.substring("/api/admin/player/".length());
        if (key.isBlank()) { HttpUtils.sendError(ex, 400, "bad key"); return; }

        Optional<PlayerSummary> ps = looksLikeUuid(key)
                ? storage.findPlayer(UUID.fromString(key))
                : storage.findPlayerByName(key);
        if (ps.isEmpty()) { HttpUtils.sendError(ex, 404, "not found"); return; }

        PlayerSummary p = ps.get();
        Map<String, Object> body = playerJson(p, /* includeIps */ true);
        body.put("linkedAccounts", storage.linkedAccounts(p.uuid(), 50).stream()
                .map(alt -> playerJson(alt, false))
                .toList());

        List<JoinEvent> joins = storage.recentJoinsForPlayer(p.uuid(), 25);
        body.put("recentJoins", joins.stream().map(ApiHandler::joinJson).toList());

        HttpUtils.sendJson(ex, 200, body);
    }

    private void routeAdminHost(HttpExchange ex, String path) throws IOException {
        String host = IpUtils.normalizeHost(path.substring("/api/admin/host/".length()));
        if (host == null) { HttpUtils.sendError(ex, 400, "bad host"); return; }

        Optional<VirtualHostSummary> vhs = storage.findVirtualHost(host);
        if (vhs.isEmpty()) { HttpUtils.sendError(ex, 404, "not found"); return; }

        VirtualHostSummary vh = vhs.get();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("host", vh.host());
        body.put("totalJoins", vh.totalJoins());
        body.put("uniquePlayers", vh.uniquePlayers());
        body.put("firstSeen", iso(vh.firstSeen()));
        body.put("lastSeen", iso(vh.lastSeen()));
        body.put("players", storage.playersForVirtualHost(host, 100).stream()
                .map(ApiHandler::playerOnHostJson).toList());
        body.put("recentJoins", storage.recentJoinsForVirtualHost(host, 25).stream()
                .map(ApiHandler::joinJson).toList());
        HttpUtils.sendJson(ex, 200, body);
    }

    private void routeAdminIp(HttpExchange ex, String path) throws IOException {
        String ip = path.substring("/api/admin/ip/".length());
        if (ip.isBlank()) { HttpUtils.sendError(ex, 400, "bad ip"); return; }

        Optional<IpSummary> is = storage.findIp(ip);
        if (is.isEmpty()) { HttpUtils.sendError(ex, 404, "not found"); return; }

        IpSummary s = is.get();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ip", s.ip());
        body.put("countryCode", s.countryCode());
        body.put("country", s.country());
        body.put("totalJoins", s.totalJoins());
        body.put("uniquePlayers", s.uniquePlayers());
        body.put("firstSeen", iso(s.firstSeen()));
        body.put("lastSeen", iso(s.lastSeen()));
        body.put("players", storage.playersForIp(ip, 100).stream()
                .map(ApiHandler::playerOnIpJson).toList());
        body.put("recentJoins", storage.recentJoinsForIp(ip, 25).stream()
                .map(ApiHandler::joinJson).toList());
        HttpUtils.sendJson(ex, 200, body);
    }

    // ------- helpers -------

    private static boolean looksLikeUuid(String s) {
        return s.length() == 36 && s.charAt(8) == '-' && s.charAt(13) == '-'
                && s.charAt(18) == '-' && s.charAt(23) == '-';
    }

    private static Map<String, Object> playerJson(PlayerSummary p, boolean includeIps) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("uuid", p.uuid().toString());
        m.put("username", p.username());
        m.put("firstSeen", iso(p.firstSeen()));
        m.put("lastSeen", iso(p.lastSeen()));
        m.put("totalJoins", p.totalJoins());
        m.put("uniqueIps", p.uniqueIps());
        m.put("countryCode", p.lastCountryCode());
        m.put("country", p.lastCountry());
        return m;
    }

    private static Map<String, Object> playerOnIpJson(PlayerOnIp p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("uuid", p.uuid().toString());
        m.put("username", p.username());
        m.put("firstSeen", iso(p.firstSeen()));
        m.put("lastSeen", iso(p.lastSeen()));
        m.put("joinsFromIp", p.joinsFromIp());
        return m;
    }

    private static Map<String, Object> bucketJson(TimeBucket b) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ts", b.bucketStartEpochMs());
        m.put("joins", b.joins());
        m.put("uniques", b.uniquePlayers());
        return m;
    }

    private static Map<String, Object> playerOnHostJson(PlayerOnHost p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("uuid", p.uuid().toString());
        m.put("username", p.username());
        m.put("firstSeen", iso(p.firstSeen()));
        m.put("lastSeen", iso(p.lastSeen()));
        m.put("joinsFromHost", p.joinsFromHost());
        return m;
    }

    private static Map<String, Object> joinJson(JoinEvent j) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("uuid", j.uuid().toString());
        m.put("username", j.username());
        m.put("ip", j.ip());
        m.put("virtualHost", j.virtualHost());
        m.put("countryCode", j.countryCode());
        m.put("country", j.country());
        m.put("joinedAt", iso(j.joinedAt()));
        return m;
    }

    private static String iso(Instant i) {
        return i == null ? null : i.toString();
    }
}
