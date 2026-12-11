package com.sow.app;

/** Dagestan bounds and zone math. */
final class Geo {
    private Geo() {}
    static final double LAT_MIN = 41.18, LAT_MAX = 44.99, LON_MIN = 45.05, LON_MAX = 48.60;
    /** Zone size in degrees (~500 m). */
    static final double CELL = 0.005;

    static boolean inDagestan(double lat, double lon) {
        return lat >= LAT_MIN && lat <= LAT_MAX && lon >= LON_MIN && lon <= LON_MAX;
    }

    static double mx(double lon) { return (lon + 180) / 360; }

    static double my(double lat) {
        double r = Math.toRadians(lat);
        return (1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2;
    }

    static long cellKey(double lat, double lon) {
        long a = (long) Math.floor(lat / CELL), b = (long) Math.floor(lon / CELL);
        return (a << 32) ^ (b & 0xffffffffL);
    }
}
