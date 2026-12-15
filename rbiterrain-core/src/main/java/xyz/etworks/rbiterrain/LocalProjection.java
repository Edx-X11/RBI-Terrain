// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

/**
 * Turns latitude and longitude into flat metres around the area's centre: x east, y north. Over a few tens of
 * kilometres this is within a part in a thousand of the true distance, which is what games want: a metre is a metre
 * (a Minecraft block, a Unity unit), with no Mercator stretch.
 */
public final class LocalProjection {
    /** Metres in one degree of latitude (and of longitude at the equator), on a sphere of the Earth's mean radius. */
    public static final double METRES_PER_DEGREE = 6_371_008.8 * Math.PI / 180;

    private final double lat0, lon0, cos0;

    public LocalProjection(double lat0, double lon0) {
        this.lat0 = lat0;
        this.lon0 = lon0;
        this.cos0 = Math.cos(Math.toRadians(lat0));
    }

    public static LocalProjection centredOn(GeoBox box) { return new LocalProjection(box.centreLat(), box.centreLon()); }

    public double x(double lon) { return (lon - lon0) * METRES_PER_DEGREE * cos0; }
    public double y(double lat) { return (lat - lat0) * METRES_PER_DEGREE; }
    public double lon(double x) { return lon0 + x / (METRES_PER_DEGREE * cos0); }
    public double lat(double y) { return lat0 + y / METRES_PER_DEGREE; }
}
