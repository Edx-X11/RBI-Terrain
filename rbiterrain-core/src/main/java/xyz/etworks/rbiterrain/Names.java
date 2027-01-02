// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.nio.file.InvalidPathException;
import java.nio.file.Paths;

/** Turns what somebody called their land into a name every system allows for a file or folder. */
public final class Names {
    private Names() {}

    /** Room is left for an ending and a number: most systems stop at 255 bytes. */
    private static final int LONGEST = 60;

    public static String file(String name, String otherwise) {
        String s = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}\\s]+", " ").trim();
        if (s.codePointCount(0, s.length()) > LONGEST) s = s.substring(0, s.offsetByCodePoints(0, LONGEST));
        try {
            Paths.get(s);
        } catch (InvalidPathException e) {
            s = s.replaceAll("[^ -~]+", " ").trim();   // Linux set to plain English letters can't write any others
        }
        // A dot at the front hides a file on Mac and Linux, and Windows drops dots and spaces from the end.
        s = s.replaceAll("^[. ]+|[. ]+$", "");
        // Names Windows keeps for itself, whatever comes after the first dot.
        if (s.matches("(?i)(con|prn|aux|nul|com[0-9]|lpt[0-9])( *\\..*)?")) s = "My " + s;
        return s.isEmpty() ? otherwise : s;
    }
}
