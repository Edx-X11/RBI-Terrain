// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.util.Locale;

/** An area on the Earth: south, west, north and east edges in degrees (WGS 84, the same as GPS and OpenStreetMap). */
public final class GeoBox {
    private final double south;
    private final double west;
    private final double north;
    private final double east;

    public GeoBox(double south, double west, double north, double east) {
        if (!(south < north)) throw new IllegalArgumentException("south must be below north");
        if (!(west < east)) throw new IllegalArgumentException("west must be left of east (areas across the date line aren't supported)");
        if (south < -85 || north > 85) throw new IllegalArgumentException("latitude must be within 85 degrees of the equator");
        if (west < -180 || east > 180) throw new IllegalArgumentException("longitude must be between -180 and 180");
        this.south = south;
        this.west = west;
        this.north = north;
        this.east = east;
    }

    public double south() { return south; }
    public double west() { return west; }
    public double north() { return north; }
    public double east() { return east; }

    /** A box of `widthM` x `heightM` metres centred on a point. */
    public static GeoBox around(double lat, double lon, double widthM, double heightM) {
        double dLat = heightM / 2 / LocalProjection.METRES_PER_DEGREE;
        double dLon = widthM / 2 / (LocalProjection.METRES_PER_DEGREE * Math.cos(Math.toRadians(lat)));
        return new GeoBox(lat - dLat, lon - dLon, lat + dLat, lon + dLon);
    }

    /** Parses "south,west,north,east" (the order Overpass uses). */
    public static GeoBox parse(String text) {
        String[] p = text.trim().split("\\s*,\\s*");
        if (p.length != 4) throw new IllegalArgumentException("expected south,west,north,east");
        try {
            return new GeoBox(Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("expected south,west,north,east in degrees, such as 55.98,-4.60,56.00,-4.56");
        }
    }

    public double centreLat() { return (south + north) / 2; }
    public double centreLon() { return (west + east) / 2; }

    /** Width and height in metres, measured through the centre. */
    public double widthMetres() { return (east - west) * LocalProjection.METRES_PER_DEGREE * Math.cos(Math.toRadians(centreLat())); }
    public double heightMetres() { return (north - south) * LocalProjection.METRES_PER_DEGREE; }

    public boolean contains(double lat, double lon) { return lat >= south && lat <= north && lon >= west && lon <= east; }

    /** "south,west,north,east" with 6 decimals (about 10 cm). */
    public String overpass() { return String.format(Locale.ROOT, "%.6f,%.6f,%.6f,%.6f", south, west, north, east); }
}
