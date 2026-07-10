package net.sapphiremc.analytics.common.util;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.regex.Pattern;

public final class IpUtils {

    /**
     * Normalizes a virtual host (the address the client used to connect) so that
     * lookups are case-insensitive and resistant to BungeeCord-style {@code \0}-suffixed
     * forwarding payloads or FML markers appended after the hostname.
     */
    public static String normalizeHost(String raw) {
        if (raw == null) return null;
        int nul = raw.indexOf('\0');
        if (nul >= 0) raw = raw.substring(0, nul);
        raw = raw.trim().toLowerCase(Locale.ROOT);
        if (raw.isEmpty()) return null;
        if (raw.length() > 253) raw = raw.substring(0, 253);
        return raw;
    }


    private static final Pattern IPV4 = Pattern.compile(
            "^((25[0-5]|2[0-4]\\d|[01]?\\d?\\d)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d?\\d)$");

    private IpUtils() { }

    public static boolean isIpv4(String value) {
        return value != null && IPV4.matcher(value).matches();
    }

    public static boolean isIpAddress(String value) {
        if (value == null) return false;
        if (isIpv4(value)) return true;
        try {
            InetAddress addr = InetAddress.getByName(value);
            return addr.getHostAddress().equalsIgnoreCase(value);
        } catch (UnknownHostException ex) {
            return false;
        }
    }

    /**
     * Masks an IPv4 to {@code a.b.x.x}. For IPv6, masks the last 96 bits as {@code prefix:x:x:x:x:x:x}.
     */
    public static String mask(String ip) {
        if (ip == null) return "?";
        if (isIpv4(ip)) {
            String[] parts = ip.split("\\.");
            return parts[0] + "." + parts[1] + ".x.x";
        }
        if (ip.contains(":")) {
            String[] parts = ip.split(":");
            if (parts.length >= 2) {
                return parts[0] + ":" + parts[1] + ":x:x:x:x:x:x";
            }
        }
        return "x.x.x.x";
    }

    public static boolean isPrivateOrLoopback(String ip) {
        try {
            InetAddress addr = InetAddress.getByName(ip);
            return addr.isLoopbackAddress()
                    || addr.isSiteLocalAddress()
                    || addr.isLinkLocalAddress()
                    || addr.isAnyLocalAddress();
        } catch (UnknownHostException ex) {
            return false;
        }
    }

    /** Resolves a hostname to its first A/AAAA address. Returns null on failure. */
    public static String resolve(String hostnameOrIp) {
        if (hostnameOrIp == null || hostnameOrIp.isBlank()) return null;
        if (isIpAddress(hostnameOrIp)) return hostnameOrIp;
        try {
            InetAddress addr = InetAddress.getByName(hostnameOrIp);
            return addr.getHostAddress();
        } catch (UnknownHostException ex) {
            return null;
        }
    }
}
