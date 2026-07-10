package net.sapphiremc.analytics.common.geo;

public record GeoResult(String countryCode, String country) {
    public static final GeoResult UNKNOWN = new GeoResult(null, null);
}
