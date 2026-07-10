# Analytics

A Minecraft plugin that tracks player joins by IP address. It works on Paper 1.21.11 and Velocity, and ships with a small built-in web panel so you can look up who has joined from a given address.

The public lookup page hides raw IPs. Staff get a separate dashboard with full details, alt detection, and join history.

## What it does

- Logs every join with UUID, username, IP, country, and timestamp.
- Counts how many times each player has joined from each IP.
- Flags possible alt accounts that share an IP.
- Resolves country from IP using the free [ip-api.com](http://ip-api.com) service (45 requests per minute, cached in memory).
- Serves a web UI on a port you choose. No reverse proxy required, though you can put one in front if you want TLS.
- Sends Discord webhook alerts when someone joins from an IP already linked to other accounts.
- Stores everything in SQLite with WAL mode. Writes happen off the main thread.

Run it on Velocity if you want the real client IP at the proxy. Run it on Paper if you only need per-server tracking.

## Build

You need JDK 21.

```bash
./gradlew build           # Linux / macOS
gradlew.bat build         # Windows
```

Built jars:

- `paper/build/libs/Analytics-Paper-1.0.0.jar`
- `velocity/build/libs/Analytics-Velocity-1.0.0.jar`

Copy the jar for your platform into `plugins/` and restart the server.

## Configuration

### Paper (`plugins/Analytics/config.yml`)

```yaml
server-name: "My Server"
database:
  file: "analytics.db"
web:
  enabled: true
  bind: "0.0.0.0"
  port: 8475
geoip:
  enabled: true
discord:
  webhook-url: ""        # leave blank to disable
  alt-threshold: 1       # alert when this many linked accounts exist on one IP
admin:
  token: ""              # generated on first start if left blank
search:
  limit: 25
```

### Velocity (`plugins/analytics/config.properties`)

Same settings, flat properties format. A default file is written on first start.

## Web panel

Open `http://your-host:8475` in a browser.

**Public page**

One search box. Enter an IP like `203.0.113.42` or a hostname like `your.ddns.net`. The server resolves it and shows every account that has joined from that address, with country flag and first/last seen times. Raw IPs are never shown on this page.

**Staff page (`/admin`)**

Paste the admin token from `config.yml`, or run `/analytics token` in-game on Paper. You can search by username, UUID, or IP. The token is saved in your browser's local storage for that device only.

If you use a reverse proxy, terminate TLS there and forward to the plugin port. The plugin does not handle HTTPS itself.

## Commands (Paper only)

| Command | What it does |
| --- | --- |
| `/analytics token` | Print the current admin token |
| `/analytics stats` | Show global counters |
| `/analytics reload` | Reload `config.yml` (port changes need a restart) |

Permission: `analytics.admin` (default: op).

Velocity does not add in-game commands. Use the web panel instead.

## Privacy

- The public API never returns full IP addresses. `/api/lookup` only gives a masked form like `203.0.113.x.x`, the country, and usernames tied to that address.
- Admin endpoints (`/api/admin/...`) need a Bearer token and do return raw IPs. Keep that token private.
- GeoIP lookups go to `ip-api.com` over HTTP. Set `geoip.enabled: false` to turn that off.
- Player heads load from `crafatar.com` in the visitor's browser.

If you operate in a region with data protection rules (GDPR and similar), you are responsible for the join records. Write a retention policy and give players a way to request deletion.

## Database

`analytics.db` is a SQLite file in WAL mode.

| Table | Purpose |
| --- | --- |
| `players` | One row per UUID with first/last seen and total joins |
| `ips` | One row per IP with country and counters |
| `joins` | Append-only log of every join event |
| `player_ips` | Links players to IPs for alt detection |

Indexes are created automatically on first run.

## License

MIT. See [LICENSE](LICENSE).
