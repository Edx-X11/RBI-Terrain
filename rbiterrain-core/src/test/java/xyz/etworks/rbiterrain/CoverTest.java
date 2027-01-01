// RBI Terrain tests, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The .tif files were made by tifffile, not by our own code: a 300 x 200 picture where each dot is (x / 7 + y / 5) % 11 * 10. */
class CoverTest {
    private static void check(String file, int sizes) throws IOException {
        byte[] all;
        try (InputStream in = CoverTest.class.getResourceAsStream("/cover/" + file)) { all = Http.readAll(in); }
        byte[] head = java.util.Arrays.copyOf(all, 300);   // so most of it has to be asked for
        List<CoverMap.Level> l = CoverMap.levels(head, (from, n) -> java.util.Arrays.copyOfRange(all, (int) from, (int) from + n));
        assertEquals(sizes, l.size());
        CoverMap.Level a = l.get(0);
        assertEquals(300, a.width);
        assertEquals(200, a.height);
        for (int y = 0; y < 200; y++)
            for (int x = 0; x < 300; x++) {
                int t = y / a.tileH * ((a.width + a.tileW - 1) / a.tileW) + x / a.tileW;
                byte[] b = CoverMap.unpack(java.util.Arrays.copyOfRange(all, (int) a.offsets[t], (int) (a.offsets[t] + a.counts[t])), a);
                assertEquals((x / 7 + y / 5) % 11 * 10, b[y % a.tileH * a.tileW + x % a.tileW] & 255);
                if (x % 16 != 0) x += 6;
            }
    }

    @Test void coverFilesAreReadHoweverTheyArePacked() throws IOException {
        check("plain.tif", 1);
        check("deflate.tif", 2);
        check("lzw.tif", 1);
        check("predicted.tif", 1);
        check("big-endian.tif", 1);
    }

    @Test void filesAreNamedByTheirCorner() {
        assertEquals("ESA_WorldCover_10m_2021_v200_N54W006_Map.tif", CoverMap.file(56.19, -4.633));
        assertEquals("ESA_WorldCover_10m_2021_v200_N51E012_Map.tif", CoverMap.file(51.05, 13.74));
        assertEquals("ESA_WorldCover_10m_2021_v200_S36E018_Map.tif", CoverMap.file(-33.96, 18.41));
        assertEquals("ESA_WorldCover_10m_2021_v200_S03W003_Map.tif", CoverMap.file(-0.1, -0.1));
    }
}
