// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Locale;

/**
 * A Roblox model that builds the land as smooth terrain when it's told to in Studio. It holds the heights and the
 * kinds of ground as text, and a short script anyone can read.
 */
public final class RobloxModel {
    private RobloxModel() {}

    /** What to type in Studio. */
    public static final String COMMAND = "require(workspace[\"RBI Terrain\"]).build()";

    /** Roblox's own limit for a piece of text is 200,000 letters. */
    private static final int PIECE = 180_000;

    /**
     * @param studs how wide the longest side comes out. A real metre is about 3.57 studs, but a place that big is
     *              slow, so land is usually shrunk
     */
    public static void write(TerrainModel m, Path file, double studs) throws IOException {
        // Roblox's ground is made of 4-stud pieces, so finer heights than that would be thrown away.
        double k = Math.min(1, Math.min(1024, Math.ceil(studs / 4)) / (double) Math.max(m.width, m.height));
        int w = Math.max(2, (int) Math.round(m.width * k)), h = Math.max(2, (int) Math.round(m.height * k));
        double per = studs / (Math.max(m.width, m.height) * m.cell);
        float low = m.min();
        double span = Math.max(1e-3, m.max() - low);
        StringBuilder t = new StringBuilder(w * h * 4);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int c = Math.min(m.width - 1, (int) ((x + 0.5) * m.width / w)), r = Math.min(m.height - 1, (int) ((y + 0.5) * m.height / h));
            number(t, (int) Math.round((m.heightAt(c, r) - low) / span * 8099));
        }
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) number(t, m.classAt(Math.min(m.width - 1, (int) ((x + 0.5) * m.width / w)), Math.min(m.height - 1, (int) ((y + 0.5) * m.height / h))).code);
        int parts = (t.length() + PIECE - 1) / PIECE;
        String source;
        try (InputStream in = RobloxModel.class.getResourceAsStream("/roblox/build.luau")) { source = new String(Http.readAll(in), StandardCharsets.UTF_8); }
        StringBuilder o = new StringBuilder(t.length() + source.length() + 4096);
        o.append("<roblox version=\"4\">\n<Item class=\"ModuleScript\" referent=\"R0\">\n<Properties>\n<string name=\"Name\">RBI Terrain</string>\n<ProtectedString name=\"Source\">").append(xml(source)).append("</ProtectedString>\n<BinaryString name=\"AttributesSerialize\">")
                .append(attributes(new String[] { "Height", "Parts", "StudsAcross", "StudsTall", "Width" }, new double[] { h, parts, m.width * m.cell * per, span * per, w })).append("</BinaryString>\n</Properties>\n");
        for (int i = 0; i < parts; i++)
            o.append("<Item class=\"StringValue\" referent=\"R").append(i + 1).append("\">\n<Properties>\n<string name=\"Name\">Land").append(i + 1).append("</string>\n<string name=\"Value\">").append(xml(t.substring(i * PIECE, Math.min(t.length(), (i + 1) * PIECE)))).append("</string>\n</Properties>\n</Item>\n");
        o.append("<Item class=\"StringValue\" referent=\"RC\">\n<Properties>\n<string name=\"Name\">Credits</string>\n<string name=\"Value\">").append(xml(m.name + "\n" + String.join("\n", m.credits))).append("</string>\n</Properties>\n</Item>\n</Item>\n</roblox>\n");
        Files.write(file, o.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** Two letters for 0 to 8099. The letters run from # to }, leaving out the backslash. */
    private static void number(StringBuilder o, int v) { o.append(letter(v / 90)).append(letter(v % 90)); }

    private static char letter(int v) { return (char) (v + 35 >= 92 ? v + 36 : v + 35); }

    private static String xml(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"); }

    /** Roblox's own way of writing named numbers: how many, then each name's length, its letters, the kind (6) and the number. */
    private static String attributes(String[] names, double[] values) {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(1024).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.putInt(names.length);
        for (int i = 0; i < names.length; i++) { byte[] n = names[i].getBytes(StandardCharsets.UTF_8); b.putInt(n.length).put(n).put((byte) 6).putDouble(values[i]); }
        return Base64.getEncoder().encodeToString(java.util.Arrays.copyOf(b.array(), b.position()));
    }

    /** What the export window says about a size. */
    public static String about(TerrainModel m, double studs) {
        double per = studs / (Math.max(m.width, m.height) * m.cell);
        return String.format(Locale.ROOT, "%,.0f × %,.0f studs, %,.0f tall. A metre becomes %.2f studs (life size is about 3.57).", m.width * m.cell * per, m.height * m.cell * per, (m.max() - m.min()) * per, per);
    }
}
