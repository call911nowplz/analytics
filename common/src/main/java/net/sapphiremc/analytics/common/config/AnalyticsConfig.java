package net.sapphiremc.analytics.common.config;

import java.nio.file.Path;

public final class AnalyticsConfig {

    private String serverName = "Minecraft Server";

    private Path databaseFile;

    private boolean webEnabled = true;
    private String webBind = "0.0.0.0";
    private int webPort = 8475;
    private String webPublicBaseUrl = "";

    private boolean geoIpEnabled = true;

    private String discordWebhookUrl = "";
    private int altThreshold = 1;

    private String adminToken = "";

    private int searchLimit = 25;

    public String serverName() { return serverName; }
    public void serverName(String v) { this.serverName = v; }

    public Path databaseFile() { return databaseFile; }
    public void databaseFile(Path v) { this.databaseFile = v; }

    public boolean webEnabled() { return webEnabled; }
    public void webEnabled(boolean v) { this.webEnabled = v; }

    public String webBind() { return webBind; }
    public void webBind(String v) { this.webBind = v; }

    public int webPort() { return webPort; }
    public void webPort(int v) { this.webPort = v; }

    public String webPublicBaseUrl() { return webPublicBaseUrl; }
    public void webPublicBaseUrl(String v) { this.webPublicBaseUrl = v; }

    public boolean geoIpEnabled() { return geoIpEnabled; }
    public void geoIpEnabled(boolean v) { this.geoIpEnabled = v; }

    public String discordWebhookUrl() { return discordWebhookUrl; }
    public void discordWebhookUrl(String v) { this.discordWebhookUrl = v; }

    public int altThreshold() { return altThreshold; }
    public void altThreshold(int v) { this.altThreshold = v; }

    public String adminToken() { return adminToken; }
    public void adminToken(String v) { this.adminToken = v; }

    public int searchLimit() { return searchLimit; }
    public void searchLimit(int v) { this.searchLimit = v; }
}
