// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain.app;

import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.io.InputStream;

/** E_DX Rose, and its light side Rose Dawn: colours, fonts and sizes. */
final class Theme {
    private Theme() {}

    static boolean light;
    static Color page, panel, raise, line, ink, bright, dim, go, onGo, warn;
    static int skyTop, skyLow;

    static Font body, bold, title;

    /** Older Javas don't make everything bigger on sharp screens, so this does. */
    static final double SCALE = scale();

    private static double scale() {
        String v = System.getProperty("java.version", ""), os = System.getProperty("os.name", "");
        double own = 0;
        try { own = Double.parseDouble(System.getProperty("rbiterrain.scale", "0")); } catch (NumberFormatException e) { own = 0; }
        if (own > 0) return Math.max(0.75, Math.min(4, own));
        if (!v.startsWith("1.") || os.startsWith("Mac") || GraphicsEnvironment.isHeadless()) return 1;
        return Math.max(1, Math.min(4, Math.round(Toolkit.getDefaultToolkit().getScreenResolution() / 24.0) / 4.0));
    }

    /** A length in the sizes everything here is drawn for. */
    static int px(double v) { return (int) Math.round(v * SCALE); }

    static void use(boolean toLight) {
        light = toLight;
        page = c(light ? 0xfbf4f5 : 0x160c12);
        panel = c(light ? 0xf6ebee : 0x1e1018);
        raise = c(light ? 0xecdbe0 : 0x301a25);
        line = c(light ? 0xdcc0c7 : 0x4a2735);
        ink = c(light ? 0x3a2430 : 0xf1dfe3);
        bright = c(light ? 0x22121a : 0xfff4f6);
        dim = c(light ? 0x6a5060 : 0xb9a0a7);
        go = c(light ? 0x933f53 : 0xe7a3ad);
        onGo = c(light ? 0xffffff : 0x1c0d14);
        warn = c(light ? 0x8d520d : 0xf0a359);
        skyTop = light ? 0xb9c9d8 : 0x2a1a26;
        skyLow = light ? 0xf6e6e6 : 0xa98390;
    }

    private static Color c(int rgb) { return new Color(rgb); }

    static void load() {
        body = font("SourceSans3-Regular.ttf", "SansSerif", Font.PLAIN).deriveFont((float) (14.5 * SCALE));
        bold = font("SourceSans3-Bold.ttf", "SansSerif", Font.BOLD).deriveFont((float) (14.5 * SCALE));
        title = font("Gelasio-Bold.ttf", "Serif", Font.BOLD).deriveFont((float) (19 * SCALE));
        use(false);
    }

    private static Font font(String file, String other, int style) {
        try (InputStream in = Theme.class.getResourceAsStream("/fonts/" + file)) {
            return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (Exception e) {   // some cut-down systems can't load fonts: theirs will do
            return new Font(other, style, 14);
        }
    }

    /** The font if it has every letter of the text, or the system's own. */
    static Font able(Font f, String text) { return text == null || f.canDisplayUpTo(text) < 0 ? f : new Font(Font.DIALOG, f == bold || f == title ? Font.BOLD : Font.PLAIN, 1).deriveFont(f.getSize2D() * 0.95f); }

    static Color mix(Color a, Color b, double t) {
        return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * t), (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t), (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    static Color clear(Color a, int alpha) { return new Color(a.getRed(), a.getGreen(), a.getBlue(), alpha); }
}
