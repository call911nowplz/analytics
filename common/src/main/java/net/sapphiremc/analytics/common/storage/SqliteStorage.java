package net.sapphiremc.analytics.common.storage;

import net.sapphiremc.analytics.common.model.HostStats;
import net.sapphiremc.analytics.common.model.IpSummary;
import net.sapphiremc.analytics.common.model.JoinEvent;
import net.sapphiremc.analytics.common.model.PlayerOnHost;
import net.sapphiremc.analytics.common.model.PlayerOnIp;
import net.sapphiremc.analytics.common.model.PlayerSummary;
import net.sapphiremc.analytics.common.model.TimeBucket;
import net.sapphiremc.analytics.common.model.VirtualHostSummary;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

public final class SqliteStorage implements Storage {

    private final Path dbFile;
    private Connection connection;

    public SqliteStorage(Path dbFile) {
        this.dbFile = dbFile;
    }

    @Override
    public synchronized void initialize() {
        try {
            Path parent = dbFile.toAbsolutePath().getParent();
            if (parent != null) Files.createDirectories(parent);

            Class.forName("org.sqlite.JDBC");
            String url = "jdbc:sqlite:" + dbFile.toAbsolutePath();
            connection = DriverManager.getConnection(url);
            connection.setAutoCommit(true);

            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL");
                st.execute("PRAGMA synchronous=NORMAL");
                st.execute("PRAGMA foreign_keys=ON");
            }

            applySchema();
        } catch (Exception ex) {
            throw new RuntimeException("Failed to initialize SQLite storage at " + dbFile, ex);
        }
    }

    private void applySchema() throws SQLException {
        try (Statement st = connection.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS players (
                        uuid           TEXT PRIMARY KEY,
                        username       TEXT NOT NULL,
                        username_lower TEXT NOT NULL,
                        first_seen     INTEGER NOT NULL,
                        last_seen      INTEGER NOT NULL,
                        total_joins    INTEGER NOT NULL DEFAULT 0
                    )
                    """);
            st.execute("CREATE INDEX IF NOT EXISTS idx_players_username_lower ON players(username_lower)");

            st.execute("""
                    CREATE TABLE IF NOT EXISTS ips (
                        ip            TEXT PRIMARY KEY,
                        country_code  TEXT,
                        country       TEXT,
                        first_seen    INTEGER NOT NULL,
                        last_seen     INTEGER NOT NULL,
                        total_joins   INTEGER NOT NULL DEFAULT 0
                    )
                    """);

            st.execute("""
                    CREATE TABLE IF NOT EXISTS joins (
                        id            INTEGER PRIMARY KEY AUTOINCREMENT,
                        uuid          TEXT NOT NULL,
                        username      TEXT NOT NULL,
                        ip            TEXT NOT NULL,
                        country_code  TEXT,
                        country       TEXT,
                        joined_at     INTEGER NOT NULL
                    )
                    """);
            st.execute("CREATE INDEX IF NOT EXISTS idx_joins_uuid_joined_at ON joins(uuid, joined_at DESC)");
            st.execute("CREATE INDEX IF NOT EXISTS idx_joins_ip_joined_at ON joins(ip, joined_at DESC)");

            st.execute("""
                    CREATE TABLE IF NOT EXISTS player_ips (
                        uuid          TEXT NOT NULL,
                        ip            TEXT NOT NULL,
                        first_seen    INTEGER NOT NULL,
                        last_seen     INTEGER NOT NULL,
                        joins         INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY (uuid, ip)
                    )
                    """);
            st.execute("CREATE INDEX IF NOT EXISTS idx_player_ips_ip ON player_ips(ip)");

            tryAddColumn("ALTER TABLE joins ADD COLUMN virtual_host TEXT");
            st.execute("CREATE INDEX IF NOT EXISTS idx_joins_vhost_joined_at ON joins(virtual_host, joined_at DESC)");

            st.execute("""
                    CREATE TABLE IF NOT EXISTS virtual_hosts (
                        host          TEXT PRIMARY KEY,
                        first_seen    INTEGER NOT NULL,
                        last_seen     INTEGER NOT NULL,
                        total_joins   INTEGER NOT NULL DEFAULT 0
                    )
                    """);

            st.execute("""
                    CREATE TABLE IF NOT EXISTS player_hosts (
                        uuid          TEXT NOT NULL,
                        host          TEXT NOT NULL,
                        first_seen    INTEGER NOT NULL,
                        last_seen     INTEGER NOT NULL,
                        joins         INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY (uuid, host)
                    )
                    """);
            st.execute("CREATE INDEX IF NOT EXISTS idx_player_hosts_host ON player_hosts(host)");
        }
    }

    private void tryAddColumn(String sql) {
        try (Statement st = connection.createStatement()) {
            st.execute(sql);
        } catch (SQLException ex) {
            // Most likely "duplicate column name" on an already-migrated DB.
            String msg = ex.getMessage();
            if (msg == null || !msg.toLowerCase(Locale.ROOT).contains("duplicate column")) {
                if (msg == null || !msg.toLowerCase(Locale.ROOT).contains("already exists")) {
                    throw new RuntimeException("Schema migration failed: " + sql, ex);
                }
            }
        }
    }

    @Override
    public synchronized void recordJoin(UUID uuid, String username, String ip, String virtualHost,
                                        String countryCode, String country) {
        long now = Instant.now().toEpochMilli();
        try {
            connection.setAutoCommit(false);

            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT INTO players(uuid, username, username_lower, first_seen, last_seen, total_joins)
                    VALUES (?,?,?,?,?,1)
                    ON CONFLICT(uuid) DO UPDATE SET
                        username = excluded.username,
                        username_lower = excluded.username_lower,
                        last_seen = excluded.last_seen,
                        total_joins = players.total_joins + 1
                    """)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, username);
                ps.setString(3, username.toLowerCase(Locale.ROOT));
                ps.setLong(4, now);
                ps.setLong(5, now);
                ps.executeUpdate();
            }

            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT INTO ips(ip, country_code, country, first_seen, last_seen, total_joins)
                    VALUES (?,?,?,?,?,1)
                    ON CONFLICT(ip) DO UPDATE SET
                        country_code = COALESCE(excluded.country_code, ips.country_code),
                        country = COALESCE(excluded.country, ips.country),
                        last_seen = excluded.last_seen,
                        total_joins = ips.total_joins + 1
                    """)) {
                ps.setString(1, ip);
                ps.setString(2, countryCode);
                ps.setString(3, country);
                ps.setLong(4, now);
                ps.setLong(5, now);
                ps.executeUpdate();
            }

            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT INTO joins(uuid, username, ip, virtual_host, country_code, country, joined_at)
                    VALUES (?,?,?,?,?,?,?)
                    """)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, username);
                ps.setString(3, ip);
                ps.setString(4, virtualHost);
                ps.setString(5, countryCode);
                ps.setString(6, country);
                ps.setLong(7, now);
                ps.executeUpdate();
            }

            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT INTO player_ips(uuid, ip, first_seen, last_seen, joins)
                    VALUES (?,?,?,?,1)
                    ON CONFLICT(uuid, ip) DO UPDATE SET
                        last_seen = excluded.last_seen,
                        joins = player_ips.joins + 1
                    """)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, ip);
                ps.setLong(3, now);
                ps.setLong(4, now);
                ps.executeUpdate();
            }

            if (virtualHost != null) {
                try (PreparedStatement ps = connection.prepareStatement("""
                        INSERT INTO virtual_hosts(host, first_seen, last_seen, total_joins)
                        VALUES (?,?,?,1)
                        ON CONFLICT(host) DO UPDATE SET
                            last_seen = excluded.last_seen,
                            total_joins = virtual_hosts.total_joins + 1
                        """)) {
                    ps.setString(1, virtualHost);
                    ps.setLong(2, now);
                    ps.setLong(3, now);
                    ps.executeUpdate();
                }

                try (PreparedStatement ps = connection.prepareStatement("""
                        INSERT INTO player_hosts(uuid, host, first_seen, last_seen, joins)
                        VALUES (?,?,?,?,1)
                        ON CONFLICT(uuid, host) DO UPDATE SET
                            last_seen = excluded.last_seen,
                            joins = player_hosts.joins + 1
                        """)) {
                    ps.setString(1, uuid.toString());
                    ps.setString(2, virtualHost);
                    ps.setLong(3, now);
                    ps.setLong(4, now);
                    ps.executeUpdate();
                }
            }

            connection.commit();
        } catch (SQLException ex) {
            try { connection.rollback(); } catch (SQLException ignored) { }
            throw new RuntimeException("Failed to record join", ex);
        } finally {
            try { connection.setAutoCommit(true); } catch (SQLException ignored) { }
        }
    }

    private static final String PLAYER_SUMMARY_BASE = """
            SELECT p.uuid, p.username, p.first_seen, p.last_seen, p.total_joins,
                   (SELECT COUNT(*) FROM player_ips pi WHERE pi.uuid = p.uuid) AS unique_ips,
                   (SELECT j.country_code FROM joins j WHERE j.uuid = p.uuid ORDER BY j.joined_at DESC LIMIT 1) AS last_cc,
                   (SELECT j.country      FROM joins j WHERE j.uuid = p.uuid ORDER BY j.joined_at DESC LIMIT 1) AS last_country
            FROM players p
            """;

    @Override
    public synchronized Optional<PlayerSummary> findPlayer(UUID uuid) {
        try (PreparedStatement ps = connection.prepareStatement(
                PLAYER_SUMMARY_BASE + " WHERE p.uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(readPlayerSummary(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new RuntimeException("findPlayer failed", ex);
        }
    }

    @Override
    public synchronized Optional<PlayerSummary> findPlayerByName(String username) {
        try (PreparedStatement ps = connection.prepareStatement(
                PLAYER_SUMMARY_BASE + " WHERE p.username_lower = ?")) {
            ps.setString(1, username.toLowerCase(Locale.ROOT));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(readPlayerSummary(rs)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new RuntimeException("findPlayerByName failed", ex);
        }
    }

    @Override
    public synchronized List<PlayerSummary> searchPlayers(String query, int limit) {
        List<PlayerSummary> out = new ArrayList<>();
        String like = "%" + query.toLowerCase(Locale.ROOT) + "%";
        try (PreparedStatement ps = connection.prepareStatement(
                PLAYER_SUMMARY_BASE + " WHERE p.username_lower LIKE ? ORDER BY p.last_seen DESC LIMIT ?")) {
            ps.setString(1, like);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(readPlayerSummary(rs));
            }
        } catch (SQLException ex) {
            throw new RuntimeException("searchPlayers failed", ex);
        }
        return out;
    }

    private PlayerSummary readPlayerSummary(ResultSet rs) throws SQLException {
        return new PlayerSummary(
                UUID.fromString(rs.getString("uuid")),
                rs.getString("username"),
                Instant.ofEpochMilli(rs.getLong("first_seen")),
                Instant.ofEpochMilli(rs.getLong("last_seen")),
                rs.getLong("total_joins"),
                rs.getLong("unique_ips"),
                rs.getString("last_cc"),
                rs.getString("last_country")
        );
    }

    @Override
    public synchronized Optional<IpSummary> findIp(String ip) {
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT i.ip, i.country_code, i.country, i.first_seen, i.last_seen, i.total_joins,
                       (SELECT COUNT(*) FROM player_ips pi WHERE pi.ip = i.ip) AS unique_players
                FROM ips i WHERE i.ip = ?
                """)) {
            ps.setString(1, ip);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                return Optional.of(new IpSummary(
                        rs.getString("ip"),
                        rs.getString("country_code"),
                        rs.getString("country"),
                        Instant.ofEpochMilli(rs.getLong("first_seen")),
                        Instant.ofEpochMilli(rs.getLong("last_seen")),
                        rs.getLong("total_joins"),
                        rs.getLong("unique_players")
                ));
            }
        } catch (SQLException ex) {
            throw new RuntimeException("findIp failed", ex);
        }
    }

    @Override
    public synchronized List<PlayerOnIp> playersForIp(String ip, int limit) {
        List<PlayerOnIp> out = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT pi.uuid, p.username, pi.first_seen, pi.last_seen, pi.joins
                FROM player_ips pi
                JOIN players p ON p.uuid = pi.uuid
                WHERE pi.ip = ?
                ORDER BY pi.last_seen DESC
                LIMIT ?
                """)) {
            ps.setString(1, ip);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new PlayerOnIp(
                            UUID.fromString(rs.getString("uuid")),
                            rs.getString("username"),
                            Instant.ofEpochMilli(rs.getLong("first_seen")),
                            Instant.ofEpochMilli(rs.getLong("last_seen")),
                            rs.getLong("joins")
                    ));
                }
            }
        } catch (SQLException ex) {
            throw new RuntimeException("playersForIp failed", ex);
        }
        return out;
    }

    @Override
    public synchronized Optional<VirtualHostSummary> findVirtualHost(String host) {
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT vh.host, vh.first_seen, vh.last_seen, vh.total_joins,
                       (SELECT COUNT(*) FROM player_hosts ph WHERE ph.host = vh.host) AS unique_players
                FROM virtual_hosts vh WHERE vh.host = ?
                """)) {
            ps.setString(1, host);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                return Optional.of(new VirtualHostSummary(
                        rs.getString("host"),
                        Instant.ofEpochMilli(rs.getLong("first_seen")),
                        Instant.ofEpochMilli(rs.getLong("last_seen")),
                        rs.getLong("total_joins"),
                        rs.getLong("unique_players")
                ));
            }
        } catch (SQLException ex) {
            throw new RuntimeException("findVirtualHost failed", ex);
        }
    }

    @Override
    public synchronized List<PlayerOnHost> playersForVirtualHost(String host, int limit) {
        List<PlayerOnHost> out = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT ph.uuid, p.username, ph.first_seen, ph.last_seen, ph.joins
                FROM player_hosts ph
                JOIN players p ON p.uuid = ph.uuid
                WHERE ph.host = ?
                ORDER BY ph.last_seen DESC
                LIMIT ?
                """)) {
            ps.setString(1, host);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new PlayerOnHost(
                            UUID.fromString(rs.getString("uuid")),
                            rs.getString("username"),
                            Instant.ofEpochMilli(rs.getLong("first_seen")),
                            Instant.ofEpochMilli(rs.getLong("last_seen")),
                            rs.getLong("joins")
                    ));
                }
            }
        } catch (SQLException ex) {
            throw new RuntimeException("playersForVirtualHost failed", ex);
        }
        return out;
    }

    @Override
    public synchronized HostStats hostStatsInWindow(String host, long sinceEpochMs) {
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT COUNT(*)               AS total_joins,
                       COUNT(DISTINCT uuid)   AS unique_players,
                       MIN(joined_at)         AS first_seen,
                       MAX(joined_at)         AS last_seen
                FROM joins
                WHERE virtual_host = ? AND joined_at >= ?
                """)) {
            ps.setString(1, host);
            ps.setLong(2, sinceEpochMs);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return HostStats.EMPTY;
                long total = rs.getLong("total_joins");
                if (total == 0) return HostStats.EMPTY;
                long first = rs.getLong("first_seen");
                long last = rs.getLong("last_seen");
                return new HostStats(
                        total,
                        rs.getLong("unique_players"),
                        Instant.ofEpochMilli(first),
                        Instant.ofEpochMilli(last)
                );
            }
        } catch (SQLException ex) {
            throw new RuntimeException("hostStatsInWindow failed", ex);
        }
    }

    @Override
    public synchronized List<PlayerOnHost> playersForVirtualHostInWindow(String host,
                                                                        long sinceEpochMs,
                                                                        int limit) {
        List<PlayerOnHost> out = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT j.uuid,
                       p.username,
                       MIN(j.joined_at) AS first_seen,
                       MAX(j.joined_at) AS last_seen,
                       COUNT(*)         AS joins
                FROM joins j
                JOIN players p ON p.uuid = j.uuid
                WHERE j.virtual_host = ? AND j.joined_at >= ?
                GROUP BY j.uuid, p.username
                ORDER BY MAX(j.joined_at) DESC
                LIMIT ?
                """)) {
            ps.setString(1, host);
            ps.setLong(2, sinceEpochMs);
            ps.setInt(3, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new PlayerOnHost(
                            UUID.fromString(rs.getString("uuid")),
                            rs.getString("username"),
                            Instant.ofEpochMilli(rs.getLong("first_seen")),
                            Instant.ofEpochMilli(rs.getLong("last_seen")),
                            rs.getLong("joins")
                    ));
                }
            }
        } catch (SQLException ex) {
            throw new RuntimeException("playersForVirtualHostInWindow failed", ex);
        }
        return out;
    }

    @Override
    public synchronized List<TimeBucket> joinSeriesForVirtualHost(String host,
                                                                  long sinceEpochMs,
                                                                  long bucketMillis) {
        if (bucketMillis <= 0) throw new IllegalArgumentException("bucketMillis must be > 0");

        List<TimeBucket> out = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT (joined_at / ?) * ? AS bucket_start,
                       COUNT(*)            AS joins,
                       COUNT(DISTINCT uuid) AS uniques
                FROM joins
                WHERE virtual_host = ? AND joined_at >= ?
                GROUP BY bucket_start
                ORDER BY bucket_start
                """)) {
            ps.setLong(1, bucketMillis);
            ps.setLong(2, bucketMillis);
            ps.setString(3, host);
            ps.setLong(4, sinceEpochMs);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new TimeBucket(
                            rs.getLong("bucket_start"),
                            rs.getLong("joins"),
                            rs.getLong("uniques")
                    ));
                }
            }
        } catch (SQLException ex) {
            throw new RuntimeException("joinSeriesForVirtualHost failed", ex);
        }
        return out;
    }

    @Override
    public synchronized List<JoinEvent> recentJoinsForPlayer(UUID uuid, int limit) {
        return recentJoins("uuid", uuid.toString(), limit);
    }

    @Override
    public synchronized List<JoinEvent> recentJoinsForIp(String ip, int limit) {
        return recentJoins("ip", ip, limit);
    }

    @Override
    public synchronized List<JoinEvent> recentJoinsForVirtualHost(String host, int limit) {
        return recentJoins("virtual_host", host, limit);
    }

    private List<JoinEvent> recentJoins(String column, String param, int limit) {
        List<JoinEvent> out = new ArrayList<>();
        // column is a hard-coded whitelist; never user-supplied.
        String sql = "SELECT id, uuid, username, ip, virtual_host, country_code, country, joined_at "
                + "FROM joins WHERE " + column + " = ? ORDER BY joined_at DESC LIMIT ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, param);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new JoinEvent(
                            rs.getLong("id"),
                            UUID.fromString(rs.getString("uuid")),
                            rs.getString("username"),
                            rs.getString("ip"),
                            rs.getString("virtual_host"),
                            rs.getString("country_code"),
                            rs.getString("country"),
                            Instant.ofEpochMilli(rs.getLong("joined_at"))
                    ));
                }
            }
        } catch (SQLException ex) {
            throw new RuntimeException("recentJoins failed", ex);
        }
        return out;
    }

    @Override
    public synchronized List<PlayerSummary> linkedAccounts(UUID uuid, int limit) {
        List<PlayerSummary> out = new ArrayList<>();
        String sql = PLAYER_SUMMARY_BASE + """
                WHERE p.uuid != ?
                  AND p.uuid IN (
                      SELECT DISTINCT pi2.uuid
                      FROM player_ips pi2
                      WHERE pi2.ip IN (SELECT pi1.ip FROM player_ips pi1 WHERE pi1.uuid = ?)
                  )
                ORDER BY p.last_seen DESC
                LIMIT ?
                """;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, uuid.toString());
            ps.setInt(3, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(readPlayerSummary(rs));
            }
        } catch (SQLException ex) {
            throw new RuntimeException("linkedAccounts failed", ex);
        }
        return out;
    }

    @Override
    public synchronized GlobalStats globalStats() {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("""
                     SELECT
                         (SELECT COUNT(*) FROM players)        AS players,
                         (SELECT COUNT(*) FROM ips)            AS ips,
                         (SELECT COUNT(*) FROM joins)          AS joins,
                         (SELECT COUNT(*) FROM virtual_hosts)  AS hosts
                     """)) {
            if (rs.next()) {
                return new GlobalStats(
                        rs.getLong("players"),
                        rs.getLong("ips"),
                        rs.getLong("joins"),
                        rs.getLong("hosts"));
            }
        } catch (SQLException ex) {
            throw new RuntimeException("globalStats failed", ex);
        }
        return new GlobalStats(0, 0, 0, 0);
    }

    @Override
    public synchronized void close() {
        if (connection != null) {
            try { connection.close(); } catch (SQLException ignored) { }
            connection = null;
        }
    }
}
