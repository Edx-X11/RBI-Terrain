// RBI Terrain tests, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.DoubleBinaryOperator;
import javax.imageio.ImageIO;

/** Fake data written straight into the download cache, so the tests run offline and always the same. */
final class Fixtures {
    private Fixtures() {}

    /** A terrarium tile whose heights come from `ground(lat, lon)`. */
    static byte[] tile(int z, int tx, int ty, DoubleBinaryOperator ground) throws IOException {
        BufferedImage img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 256; y++)
            for (int x = 0; x < 256; x++) {
                double lat = Tiles.lat(ty + (y + 0.5) / 256.0, z), lon = Tiles.lon(tx + (x + 0.5) / 256.0, z);
                img.setRGB(x, y, Elevation.encode(ground.applyAsDouble(lat, lon)));
            }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    /** Writes every tile covering the box (with a margin) at zoom z into the cache. */
    static void tiles(Path cache, GeoBox box, int z, DoubleBinaryOperator ground) throws IOException {
        int x0 = (int) Math.floor(Tiles.x(box.west(), z)) - 1, x1 = (int) Math.floor(Tiles.x(box.east(), z)) + 1;
        int y0 = (int) Math.floor(Tiles.y(box.north(), z)) - 1, y1 = (int) Math.floor(Tiles.y(box.south(), z)) + 1;
        Path dir = cache.resolve("terrarium");
        Files.createDirectories(dir);
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++) Files.write(dir.resolve(Elevation.key(z, x, y)), tile(z, x, y, ground));
    }

    static void overpass(Path cache, GeoBox box, String json) throws IOException {
        Path dir = cache.resolve("overpass");
        Files.createDirectories(dir);
        Files.write(dir.resolve(Http.key("overpass-v1", Osm.query(box)) + ".json"), json.getBytes(StandardCharsets.UTF_8));
    }

    /** "lat,lon" points as Overpass geometry JSON. */
    static String geom(double... latlon) {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < latlon.length; i += 2) {
            if (i > 0) b.append(',');
            b.append("{\"lat\":").append(latlon[i]).append(",\"lon\":").append(latlon[i + 1]).append('}');
        }
        return b.append(']').toString();
    }

    /** A square ring around a point, `d` degrees each side of it. */
    static double[] square(double lat, double lon, double d) {
        return new double[] { lat - d, lon - d, lat - d, lon + d, lat + d, lon + d, lat + d, lon - d, lat - d, lon - d };
    }
}
