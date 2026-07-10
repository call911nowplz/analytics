package net.sapphiremc.analytics.common.model;

public record TimeBucket(long bucketStartEpochMs, long joins, long uniquePlayers) {
}
