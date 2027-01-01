// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.io.BufferedOutputStream;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;

/** 3D models: glTF (.glb) and OBJ for engines and Blender, STL for 3D printers. Y is up, and a unit is a metre. */
public final class Meshes {
    private Meshes() {}

    /** Triangles in the making. */
    public static final class Mesh {
        public float[] v = new float[1024], uv = new float[0];
        public int[] tri = new int[1024];
        public int vn, tn;
        final boolean textured;

        Mesh(boolean textured) { this.textured = textured; if (textured) uv = new float[1024]; }

        int vertex(double x, double y, double z, double s, double t) {
            if (vn * 3 + 3 > v.length) v = Arrays.copyOf(v, v.length * 2);
            v[vn * 3] = (float) x;
            v[vn * 3 + 1] = (float) y;
            v[vn * 3 + 2] = (float) z;
            if (textured) {
                if (vn * 2 + 2 > uv.length) uv = Arrays.copyOf(uv, uv.length * 2);
                uv[vn * 2] = (float) s;
                uv[vn * 2 + 1] = (float) t;
            }
            return vn++;
        }

        void face(int a, int b, int c) {
            if (tn * 3 + 3 > tri.length) tri = Arrays.copyOf(tri, tri.length * 2);
            tri[tn * 3] = a;
            tri[tn * 3 + 1] = b;
            tri[tn * 3 + 2] = c;
            tn++;
        }

        /** Smooth directions out of the surface. */
        float[] normals() {
            float[] n = new float[vn * 3];
            for (int t = 0; t < tn; t++) {
                int a = tri[t * 3] * 3, b = tri[t * 3 + 1] * 3, c = tri[t * 3 + 2] * 3;
                float ux = v[b] - v[a], uy = v[b + 1] - v[a + 1], uz = v[b + 2] - v[a + 2], wx = v[c] - v[a], wy = v[c + 1] - v[a + 1], wz = v[c + 2] - v[a + 2];
                float nx = uy * wz - uz * wy, ny = uz * wx - ux * wz, nz = ux * wy - uy * wx;
                for (int i : new int[] { a, b, c }) { n[i] += nx; n[i + 1] += ny; n[i + 2] += nz; }
            }
            for (int i = 0; i < n.length; i += 3) {
                double l = Math.sqrt(n[i] * (double) n[i] + n[i + 1] * (double) n[i + 1] + n[i + 2] * (double) n[i + 2]);
                if (l < 1e-20) { n[i] = 0; n[i + 1] = 1; n[i + 2] = 0; continue; }
                n[i] /= (float) l;
                n[i + 1] /= (float) l;
                n[i + 2] /= (float) l;
            }
            return n;
        }
    }

    /** The ground, with at most `most` points a side. x is east, z is south. */
    public static Mesh ground(TerrainModel m, int most) {
        int step = Math.max(1, (int) Math.ceil(Math.max(m.width, m.height) / (double) most)), w = (m.width - 1) / step + 1, d = (m.height - 1) / step + 1;
        Mesh o = new Mesh(true);
        for (int z = 0; z < d; z++)
            for (int x = 0; x < w; x++) {
                int c = z == d - 1 && x == w - 1 ? m.width - 1 : Math.min(m.width - 1, x == w - 1 ? m.width - 1 : x * step), r = Math.min(m.height - 1, z == d - 1 ? m.height - 1 : z * step);
                o.vertex(m.x(c), m.heightAt(c, r), -m.y(r), (c + 0.5) / m.width, (r + 0.5) / m.height);
            }
        for (int z = 0; z < d - 1; z++)
            for (int x = 0; x < w - 1; x++) {
                int i = z * w + x;
                o.face(i, i + w, i + 1);
                o.face(i + 1, i + w, i + w + 1);
            }
        return o;
    }

    /** Every building as a block with walls and a flat roof, going a little into the ground. */
    public static Mesh buildings(TerrainModel m) {
        Mesh o = new Mesh(false);
        for (TerrainModel.Building b : m.buildings) {
            double[] r = tidy(b.ring());
            int n = r.length / 2;
            if (n < 3) continue;
            double low = Exports.groundUnder(m, b.ring()) - 1, high = low + 1 + b.heightM();
            int first = o.vn;
            for (int i = 0; i < n; i++) o.vertex(r[i * 2], high, -r[i * 2 + 1], 0, 0);
            for (int[] t : triangles(r)) o.face(first + t[0], first + t[1], first + t[2]);
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n, a = o.vertex(r[i * 2], low, -r[i * 2 + 1], 0, 0), c = o.vertex(r[j * 2], low, -r[j * 2 + 1], 0, 0);
                int e = o.vertex(r[j * 2], high, -r[j * 2 + 1], 0, 0), f = o.vertex(r[i * 2], high, -r[i * 2 + 1], 0, 0);
                o.face(a, c, e);
                o.face(a, e, f);
            }
        }
        return o;
    }

    /** The ring without its repeated last point or doubled points, going anticlockwise seen from above. */
    static double[] tidy(double[] ring) {
        double[] o = new double[ring.length];
        int n = 0;
        for (int i = 0; i < ring.length; i += 2) {
            if (n > 0 && Math.hypot(ring[i] - o[n - 2], ring[i + 1] - o[n - 1]) < 0.01) continue;
            o[n++] = ring[i];
            o[n++] = ring[i + 1];
        }
        while (n > 4 && Math.hypot(o[0] - o[n - 2], o[1] - o[n - 1]) < 0.01) n -= 2;
        double area = 0;
        for (int i = 0; i < n; i += 2) { int j = (i + 2) % n; area += o[i] * o[j + 1] - o[j] * o[i + 1]; }
        o = Arrays.copyOf(o, n);
        return area < 0 ? Rings.reverse(o) : o;
    }

    /** Cuts an anticlockwise outline into triangles by taking off its corners one at a time. */
    public static List<int[]> triangles(double[] r) {
        List<Integer> left = new ArrayList<>();
        for (int i = 0; i < r.length / 2; i++) left.add(i);
        List<int[]> out = new ArrayList<>();
        int tries = 0;
        for (int i = 0; left.size() > 3 && tries <= left.size(); ) {
            int n = left.size(), a = left.get((i + n - 1) % n), b = left.get(i % n), c = left.get((i + 1) % n);
            boolean ear = cross(r, a, b, c) > 1e-9;
            for (int k = 0; ear && k < n; k++) {
                int p = left.get(k);
                if (p != a && p != b && p != c && cross(r, a, b, p) >= 0 && cross(r, b, c, p) >= 0 && cross(r, c, a, p) >= 0) ear = false;
            }
            if (ear) {
                out.add(new int[] { a, b, c });
                left.remove(i % n);
                tries = 0;
                if (i >= left.size()) i = 0;
            } else {
                i = (i + 1) % n;
                tries++;
            }
        }
        // A last triangle, or a fan over whatever a crossed-over outline left behind.
        for (int k = 1; k + 1 < left.size(); k++) out.add(new int[] { left.get(0), left.get(k), left.get(k + 1) });
        return out;
    }

    private static double cross(double[] r, int a, int b, int c) {
        return (r[b * 2] - r[a * 2]) * (r[c * 2 + 1] - r[a * 2 + 1]) - (r[b * 2 + 1] - r[a * 2 + 1]) * (r[c * 2] - r[a * 2]);
    }

    /** The ground's own colours as a picture, with its natural mottling but no shading, since the engine lights it. */
    static byte[] texture(TerrainModel m, int most) throws IOException {
        double k = Math.min(1, most / (double) Math.max(m.width, m.height));
        int w = Math.max(1, (int) (m.width * k)), h = Math.max(1, (int) (m.height * k));
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        Noise n = new Noise(9);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                LandClass c = m.classAt((int) (x / k), (int) (y / k));
                img.setRGB(x, y, Exports.tint(c.natural(), c == LandClass.WATER ? 1 : 1 + n.hills(x * 0.11, y * 0.11, 3) * 0.16));
            }
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(img, "png", o);
        return o.toByteArray();
    }

    // ------------------------------------------------------------ glTF

    public static void glb(TerrainModel m, Path file, int most) throws IOException {
        Mesh ground = ground(m, most), houses = buildings(m);
        ByteArrayOutputStream bin = new ByteArrayOutputStream();
        List<Object> views = new ArrayList<>(), accessors = new ArrayList<>(), meshes = new ArrayList<>(), nodes = new ArrayList<>();
        mesh("Ground", 0, ground, bin, views, accessors, meshes, nodes);
        if (houses.tn > 0) mesh("Buildings", 1, houses, bin, views, accessors, meshes, nodes);
        int picture = view(bin, views, texture(m, 4096), 0);
        Map<String, Object> g = new LinkedHashMap<>();
        g.put("asset", map("version", "2.0", "generator", "RBI Terrain", "copyright", String.join(" | ", m.credits)));
        g.put("scene", 0);
        List<Object> ids = new ArrayList<>();
        for (int i = 0; i < nodes.size(); i++) ids.add(i);
        g.put("scenes", Arrays.<Object>asList(map("name", m.name, "nodes", ids)));
        g.put("nodes", nodes);
        g.put("meshes", meshes);
        g.put("materials", Arrays.<Object>asList(
                map("name", "Ground", "pbrMetallicRoughness", map("baseColorTexture", map("index", 0), "metallicFactor", 0, "roughnessFactor", 0.95)),
                map("name", "Buildings", "pbrMetallicRoughness", map("baseColorFactor", Arrays.<Object>asList(0.58, 0.36, 0.3, 1), "metallicFactor", 0, "roughnessFactor", 0.9))));
        g.put("textures", Arrays.<Object>asList(map("source", 0, "sampler", 0)));
        g.put("samplers", Arrays.<Object>asList(map("magFilter", 9729, "minFilter", 9987, "wrapS", 33071, "wrapT", 33071)));
        g.put("images", Arrays.<Object>asList(map("bufferView", picture, "mimeType", "image/png")));
        g.put("accessors", accessors);
        g.put("bufferViews", views);
        g.put("buffers", Arrays.<Object>asList(map("byteLength", bin.size())));
        byte[] json = Json.write(g).getBytes(StandardCharsets.UTF_8);
        int jl = (json.length + 3) & ~3;
        ByteBuffer head = ByteBuffer.allocate(20 + jl + 8).order(ByteOrder.LITTLE_ENDIAN);
        head.putInt(0x46546C67).putInt(2).putInt(20 + jl + 8 + bin.size()).putInt(jl).putInt(0x4E4F534A).put(json);
        while (head.position() < 20 + jl) head.put((byte) ' ');
        head.putInt(bin.size()).putInt(0x004E4942);
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(file))) {
            out.write(head.array());
            bin.writeTo(out);
        }
    }

    private static int view(ByteArrayOutputStream bin, List<Object> views, byte[] data, int target) throws IOException {
        Map<String, Object> v = map("buffer", 0, "byteOffset", bin.size(), "byteLength", data.length);
        if (target > 0) v.put("target", target);
        views.add(v);
        bin.write(data);
        while (bin.size() % 4 != 0) bin.write(0);
        return views.size() - 1;
    }

    private static byte[] floats(float[] f, int n) {
        ByteBuffer b = ByteBuffer.allocate(n * 4).order(ByteOrder.LITTLE_ENDIAN);
        b.asFloatBuffer().put(f, 0, n);
        return b.array();
    }

    private static void mesh(String name, int material, Mesh s, ByteArrayOutputStream bin, List<Object> views, List<Object> acc, List<Object> meshes, List<Object> nodes) throws IOException {
        List<Object> lo = new ArrayList<>(), hi = new ArrayList<>();
        for (int k = 0; k < 3; k++) {
            float a = Float.MAX_VALUE, b = -Float.MAX_VALUE;
            for (int i = 0; i < s.vn; i++) { a = Math.min(a, s.v[i * 3 + k]); b = Math.max(b, s.v[i * 3 + k]); }
            lo.add(a);
            hi.add(b);
        }
        Map<String, Object> at = new LinkedHashMap<>();
        at.put("POSITION", acc.size());
        Map<String, Object> pos = map("bufferView", view(bin, views, floats(s.v, s.vn * 3), 34962), "componentType", 5126, "count", s.vn, "type", "VEC3");
        pos.put("min", lo);
        pos.put("max", hi);
        acc.add(pos);
        at.put("NORMAL", acc.size());
        acc.add(map("bufferView", view(bin, views, floats(s.normals(), s.vn * 3), 34962), "componentType", 5126, "count", s.vn, "type", "VEC3"));
        if (s.textured) {
            at.put("TEXCOORD_0", acc.size());
            acc.add(map("bufferView", view(bin, views, floats(s.uv, s.vn * 2), 34962), "componentType", 5126, "count", s.vn, "type", "VEC2"));
        }
        ByteBuffer ib = ByteBuffer.allocate(s.tn * 12).order(ByteOrder.LITTLE_ENDIAN);
        ib.asIntBuffer().put(s.tri, 0, s.tn * 3);
        int ix = acc.size();
        acc.add(map("bufferView", view(bin, views, ib.array(), 34963), "componentType", 5125, "count", s.tn * 3, "type", "SCALAR"));
        nodes.add(map("name", name, "mesh", meshes.size()));
        meshes.add(map("name", name, "primitives", Arrays.<Object>asList(map("attributes", at, "indices", ix, "material", material))));
    }

    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    // ------------------------------------------------------------ OBJ

    /** An .obj with its .mtl and colour picture beside it. */
    public static void obj(TerrainModel m, Path file, int most) throws IOException {
        String base = file.getFileName().toString().replaceAll("\\.obj$", ""), safe = base.replace(' ', '_');
        Path dir = file.toAbsolutePath().getParent();
        Files.write(dir.resolve(safe + "-colour.png"), texture(m, 4096));
        Files.write(dir.resolve(safe + ".mtl"), ("newmtl ground\nKd 1 1 1\nmap_Kd " + safe + "-colour.png\n\nnewmtl buildings\nKd 0.72 0.52 0.46\n").getBytes(StandardCharsets.UTF_8));
        Mesh g = ground(m, most), h = buildings(m);
        try (BufferedWriter w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            for (String c : m.credits) w.write("# " + c + "\n");
            w.write("mtllib " + safe + ".mtl\n");
            part(w, "ground", g, 1);
            if (h.tn > 0) part(w, "buildings", h, 1 + g.vn);
        }
    }

    private static void part(BufferedWriter w, String name, Mesh s, int from) throws IOException {
        w.write("o " + name + "\nusemtl " + name + "\n");
        for (int i = 0; i < s.vn; i++) w.write(String.format(Locale.ROOT, "v %.3f %.3f %.3f\n", s.v[i * 3], s.v[i * 3 + 1], s.v[i * 3 + 2]));
        if (s.textured) for (int i = 0; i < s.vn; i++) w.write(String.format(Locale.ROOT, "vt %.6f %.6f\n", s.uv[i * 2], 1 - s.uv[i * 2 + 1]));
        for (int t = 0; t < s.tn; t++) {
            w.write('f');
            for (int k = 0; k < 3; k++) {
                int v = s.tri[t * 3 + k] + from;
                w.write(s.textured ? " " + v + "/" + v : " " + v);
            }
            w.write('\n');
        }
    }

    // ------------------------------------------------------------ STL

    /**
     * A solid block for a 3D printer, with the land on top and a flat underside: `sideMm` along its longest side, on
     * a base `baseMm` thick, with the height stretched by `tall`. Millimetres, with Z up.
     */
    public static void stl(TerrainModel m, Path file, int most, double sideMm, double baseMm, double tall) throws IOException {
        int step = Math.max(1, (int) Math.ceil(Math.max(m.width, m.height) / (double) most)), w = (m.width - 1) / step + 1, d = (m.height - 1) / step + 1;
        double k = sideMm / (step * m.cell * Math.max(w - 1, d - 1)), cell = step * m.cell * k;
        float low = m.min();
        long tris = 2L * (w - 1) * (d - 1) * 2 + 4L * (w - 1) + 4L * (d - 1);
        ByteBuffer b = ByteBuffer.allocate(50 * 4096).order(ByteOrder.LITTLE_ENDIAN);
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(file))) {
            byte[] head = new byte[80];
            byte[] t = ("RBI Terrain: " + m.name).getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(t, 0, head, 0, Math.min(80, t.length));
            out.write(head);
            out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt((int) tris).array());
            Solid s = (x, z) -> new double[] { x * cell, (d - 1 - z) * cell, baseMm + (m.heightAt(Math.min(m.width - 1, x * step), Math.min(m.height - 1, z * step)) - low) * k * tall };
            for (int z = 0; z < d - 1; z++)
                for (int x = 0; x < w - 1; x++) {
                    double[] p = s.at(x, z), q = s.at(x + 1, z), r = s.at(x, z + 1), e = s.at(x + 1, z + 1);
                    tri(out, b, p, r, q);
                    tri(out, b, q, r, e);
                    tri(out, b, down(p), down(q), down(r));
                    tri(out, b, down(q), down(e), down(r));
                }
            for (int x = 0; x < w - 1; x++) {
                side(out, b, s.at(x + 1, 0), s.at(x, 0));
                side(out, b, s.at(x, d - 1), s.at(x + 1, d - 1));
            }
            for (int z = 0; z < d - 1; z++) {
                side(out, b, s.at(0, z), s.at(0, z + 1));
                side(out, b, s.at(w - 1, z + 1), s.at(w - 1, z));
            }
            out.write(b.array(), 0, b.position());
        }
    }

    private interface Solid { double[] at(int x, int z); }

    private static double[] down(double[] p) { return new double[] { p[0], p[1], 0 }; }

    private static void side(OutputStream out, ByteBuffer b, double[] p, double[] q) throws IOException {
        tri(out, b, down(p), down(q), q);
        tri(out, b, down(p), q, p);
    }

    private static void tri(OutputStream out, ByteBuffer b, double[] p, double[] q, double[] r) throws IOException {
        if (b.remaining() < 50) { out.write(b.array(), 0, b.position()); ((java.nio.Buffer) b).clear(); }
        double ux = q[0] - p[0], uy = q[1] - p[1], uz = q[2] - p[2], vx = r[0] - p[0], vy = r[1] - p[1], vz = r[2] - p[2];
        double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx, l = Math.max(1e-12, Math.sqrt(nx * nx + ny * ny + nz * nz));
        b.putFloat((float) (nx / l)).putFloat((float) (ny / l)).putFloat((float) (nz / l));
        for (double[] v : new double[][] { p, q, r }) b.putFloat((float) v[0]).putFloat((float) v[1]).putFloat((float) v[2]);
        b.putShort((short) 0);
    }
}
