// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;

/** The land as one web page that turns in 3D: open it, send it, or put it on a site. It loads nothing from anywhere. */
public final class WebPage {
    private WebPage() {}

    public static void write(TerrainModel m, Path file, int points) throws IOException {
        double k = Math.min(1, points / (double) Math.max(m.width, m.height));
        int w = Math.max(2, (int) Math.round(m.width * k)), h = Math.max(2, (int) Math.round(m.height * k));
        float low = m.min();
        double span = Math.max(1e-3, m.max() - low);
        ByteBuffer hs = ByteBuffer.allocate(w * h * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) hs.putShort((short) Math.round((m.groundAt(m.x(0) + (m.x(m.width - 1) - m.x(0)) * x / (w - 1), m.y(0) + (m.y(m.height - 1) - m.y(0)) * y / (h - 1)) - low) / span * 65535));
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("name", m.name);
        o.put("about", String.format(Locale.ROOT, "%.1f × %.1f km, %.0f to %.0f m high", m.width * m.cell / 1000, m.height * m.cell / 1000, low, m.max()));
        o.put("width", w);
        o.put("height", h);
        o.put("metresWide", m.width * m.cell);
        o.put("metresDeep", m.height * m.cell);
        o.put("low", low);
        o.put("span", span);
        o.put("heights", Base64.getEncoder().encodeToString(hs.array()));
        o.put("colour", Base64.getEncoder().encodeToString(jpeg(Meshes.texture(m, 2048))));
        Meshes.Mesh b = Meshes.buildings(m);
        if (b.tn > 0) {
            ByteBuffer bb = ByteBuffer.allocate(b.tn * 36).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < b.tn * 3; i++) for (int a = 0; a < 3; a++) bb.putFloat(b.v[b.tri[i] * 3 + a]);
            o.put("houses", Base64.getEncoder().encodeToString(bb.array()));
        }
        o.put("credits", m.credits);
        String page;
        try (InputStream in = WebPage.class.getResourceAsStream("/web/page.html")) { page = new String(Http.readAll(in), StandardCharsets.UTF_8); }
        int at = page.indexOf("@LAND@");
        // Nothing in a name can close the script it's in.
        String land = Json.write(o).replace("<", "\\u003c");
        Files.write(file, (page.substring(0, at) + land + page.substring(at + 6)).getBytes(StandardCharsets.UTF_8));
    }

    /** A picture with sides that are powers of two, so browsers can blur it properly in the distance. */
    private static byte[] jpeg(byte[] png) throws IOException {
        BufferedImage a = ImageIO.read(new java.io.ByteArrayInputStream(png));
        int w = Math.min(2048, Integer.highestOneBit(a.getWidth() * 2 - 1)), h = Math.min(2048, Integer.highestOneBit(a.getHeight() * 2 - 1));
        BufferedImage b = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = b.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(a, 0, 0, w, h, null);
        g.dispose();
        ImageWriter wr = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (javax.imageio.stream.ImageOutputStream s = ImageIO.createImageOutputStream(out)) {
            ImageWriteParam p = wr.getDefaultWriteParam();
            p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            p.setCompressionQuality(0.85f);
            wr.setOutput(s);
            wr.write(null, new IIOImage(b, null, null), p);
        } finally {
            wr.dispose();
        }
        return out.toByteArray();
    }
}
