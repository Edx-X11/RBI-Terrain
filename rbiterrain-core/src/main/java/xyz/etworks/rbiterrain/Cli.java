// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;

/**
 * The command line:
 * <pre>
 *   rbiterrain places
 *   rbiterrain build --place loch-lomond [--cell 20] [--out out] [--cache ~/.cache/rbi-terrain] [--offline] [--web 512]
 *   rbiterrain build --bbox 55.98,-4.60,56.00,-4.56 --name "My area" ...
 * </pre>
 * A build writes NAME.rbiterrain, NAME-preview.png and NAME-web.json into --out.
 */
public final class Cli {
    private Cli() {}

    public static void main(String[] args) throws Exception {
        try {
            run(args);
        } catch (java.nio.file.NoSuchFileException e) {
            System.err.println("rbiterrain: can't find " + e.getMessage());
            System.exit(1);
        } catch (IllegalArgumentException | java.io.IOException e) {
            System.err.println("rbiterrain: " + e.getMessage());
            System.exit(1);
        } catch (ArrayIndexOutOfBoundsException e) {
            System.err.println("rbiterrain: the last option needs a value");
            System.exit(1);
        }
    }

    private static void run(String[] args) throws Exception {
        if (args.length == 0 || args[0].equals("--help") || args[0].equals("-h")) { help(); return; }
        switch (args[0]) {
            case "places": {
                for (Places.Place p : Places.all())
                    System.out.printf(Locale.ROOT, "%-12s %-18s %.1f x %.1f km  %s%n", p.id(), p.name(), p.box().widthMetres() / 1000, p.box().heightMetres() / 1000, p.about());
                break;
            }
            case "--version": System.out.println("RBI Terrain " + Http.version()); break;
            case "build": build(args); break;
            case "make": make(args); break;
            case "export": export(args); break;
            default: { System.err.println("unknown command: " + args[0]); help(); System.exit(2); } break;
        }
    }

    private static double number(String option, String text, double least, double most) {
        double v;
        try { v = Double.parseDouble(text); } catch (NumberFormatException e) { v = Double.NaN; }
        if (!(v >= least && v <= most)) throw new IllegalArgumentException(String.format(Locale.ROOT, "%s takes a number from %s to %s, not \"%s\"", option, plain(least), plain(most), text));
        return v;
    }

    private static String plain(double v) { return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v); }

    private static Generator.Style style(String text) {
        StringBuilder all = new StringBuilder();
        for (Generator.Style s : Generator.Style.values()) {
            if (s.name().equalsIgnoreCase(text)) return s;
            all.append(all.length() == 0 ? "" : ", ").append(s.name().toLowerCase(Locale.ROOT));
        }
        throw new IllegalArgumentException("--style can be " + all);
    }

    private static String dashes(String name) {
        String s = name.replaceAll("[^\\p{L}\\p{M}\\p{N}]+", "-").replaceAll("^-|-$", "");
        return Names.file(s, "land").replace(' ', '-');
    }

    private static void build(String[] args) throws Exception {
        String place = null, bbox = null, name = null, out = "out", cache = null;
        double cell = 0;
        int web = 512, max = 2048;
        boolean offline = false, cover = true, osm = true, lidar = true;
        for (int i = 1; i < args.length; i++) {
            switch (args[i]) {
                case "--place": place = args[++i]; break;
                case "--bbox": bbox = args[++i]; break;
                case "--name": name = args[++i]; break;
                case "--cell": cell = number("--cell", args[++i], 0, 100000); break;
                case "--max": max = (int) number("--max", args[++i], 16, 8192); break;
                case "--out": out = args[++i]; break;
                case "--cache": cache = args[++i]; break;
                case "--web": web = (int) number("--web", args[++i], 16, 4096); break;
                case "--offline": offline = true; break;
                case "--no-satellite": cover = false; break;
                case "--no-lidar": lidar = false; break;
                case "--no-osm": osm = false; break;
                default: throw new IllegalArgumentException("unknown option " + args[i]);
            }
        }
        GeoBox box;
        String id;
        if (place != null) {
            Places.Place p = Places.get(place);
            box = p.box();
            id = p.id();
            if (name == null) name = p.name();
        } else if (bbox != null) {
            box = GeoBox.parse(bbox);
            id = name == null ? "area" : dashes(name).toLowerCase(Locale.ROOT);
            if (name == null) name = "Area";
        } else throw new IllegalArgumentException("give --place or --bbox");

        Path cacheDir = cache != null ? Paths.get(cache) : Paths.get(System.getProperty("user.home"), ".cache", "rbi-terrain");
        Http http = new Http(cacheDir, !offline, 1100);
        TerrainModel m = new TerrainBuilder(http).cell(cell).maxCells(max).satellite(cover).osm(osm).lidar(lidar).log(System.out::println).build(name, box);
        Path dir = Paths.get(out);
        Files.createDirectories(dir);
        Exports.writePackage(m, dir.resolve(id + ".rbiterrain"));
        Files.write(dir.resolve(id + "-preview.png"), Exports.previewPng(m, 2048));
        Files.write(dir.resolve(id + "-web.json"), Json.write(Exports.web(m, web)).getBytes(StandardCharsets.UTF_8));
        System.out.printf(Locale.ROOT, "heights %.0f to %.0f m, %d buildings, %d roads/rails/rivers%n", m.min(), m.max(), m.buildings.size(), m.ways.size());
        System.out.println("wrote " + dir.resolve(id + ".rbiterrain"));
        for (String c : m.credits) System.out.println("  " + c);
    }

    /** rbiterrain make --style highlands --km 4 --out land.rbiterrain */
    private static void make(String[] a) throws Exception {
        Generator.Style style = Generator.Style.HIGHLANDS;
        double km = 4, relief = 500, rain = 0.5;
        int cells = 1024;
        long seed = System.nanoTime() % 1_000_000;
        String out = null, name = null;
        for (int i = 1; i < a.length; i++) {
            switch (a[i]) {
                case "--style": style = style(a[++i]); break;
                case "--km": km = number("--km", a[++i], 0.001, 20000); break;
                case "--height": relief = number("--height", a[++i], 0, 20000); break;
                case "--rain": rain = number("--rain", a[++i], 0, 1); break;
                case "--cells": cells = (int) number("--cells", a[++i], 16, 8192); break;
                case "--seed": seed = Long.parseLong(a[++i]); break;
                case "--name": name = a[++i]; break;
                case "--out": out = a[++i]; break;
                default: throw new IllegalArgumentException("unknown option " + a[i]);
            }
        }
        if (cells < 16 || cells > 8192 || !(km > 0)) throw new IllegalArgumentException("--cells must be 16 to 8192, and --km more than 0");
        TerrainModel m = Generator.make(style, cells, km * 1000, relief, rain, seed, (w, p) -> {}, () -> false);
        if (name != null) m.name = name;
        Path to = Paths.get(out == null ? style.name().toLowerCase(Locale.ROOT) + "-" + seed + ".rbiterrain" : out);
        Exports.writePackage(m, to);
        System.out.println("wrote " + to + " (seed " + seed + ")");
    }

    /** rbiterrain export land.rbiterrain --to minecraft --out ~/.minecraft/saves --block 2 */
    private static void export(String[] a) throws Exception {
        String from = null, to = "minecraft", out = ".", game = null;
        double block = 1, studs = 2048, mm = 150, base = 4, tall = 1;
        Double sea = null;
        int points = 1024, size = 0;
        BlockPlan.Options o = new BlockPlan.Options();
        for (int i = 1; i < a.length; i++) {
            switch (a[i]) {
                case "--to": to = a[++i]; break;
                case "--out": out = a[++i]; break;
                case "--game": game = a[++i]; break;
                case "--block": block = number("--block", a[++i], 0.01, 10000); break;
                case "--sea": sea = number("--sea", a[++i], -12000, 12000); break;
                case "--points": points = (int) number("--points", a[++i], 2, 8192); break;
                case "--size": size = (int) number("--size", a[++i], 17, 8193); break;
                case "--studs": studs = number("--studs", a[++i], 16, 100000); break;
                case "--mm": mm = number("--mm", a[++i], 5, 5000); break;
                case "--taller": tall = number("--taller", a[++i], 0.1, 20); break;
                case "--caves": o.caves = true; break;
                case "--ores": o.ores = true; break;
                case "--no-trees": o.trees = false; break;
                case "--no-buildings": o.buildings = false; break;
                default:
                    if (from != null || a[i].startsWith("--")) throw new IllegalArgumentException("unknown option " + a[i]);
                    from = a[i];
            }
        }
        if (from == null) throw new IllegalArgumentException("which .rbiterrain file?");
        if (!(block > 0)) throw new IllegalArgumentException("--block must be more than 0");
        TerrainModel m = PackageReader.read(Paths.get(from));
        Path dir = Paths.get(out);
        Files.createDirectories(dir);
        String name = dashes(m.name);
        GamePalette g = game == null ? GamePalette.minecraft() : GamePalette.parse(new String(Files.readAllBytes(Paths.get(game)), StandardCharsets.UTF_8));
        o.metresPerBlock = block;
        o.seaMetres = sea == null ? BlockPlan.seaFor(m) : sea;
        double need = BlockPlan.fit(m, o.seaMetres, g);
        if (need > block && (to.equals("minecraft") || to.equals("schem"))) { o.metresPerBlockUp = need; System.out.printf(Locale.ROOT, "the height is squashed to %.0f%% to fit the game%n", block / need * 100); }
        Path file;
        switch (to) {
            case "minecraft": file = MinecraftWorld.write(new BlockPlan(m, o, g), g, m.name, dir, p -> {}, () -> false); break;
            case "schem": MinecraftWorld.schem(new BlockPlan(m, o, g), g, file = dir.resolve(name + ".schem"), p -> {}, () -> false); break;
            case "glb": Meshes.glb(m, file = dir.resolve(name + ".glb"), points); break;
            case "obj": Meshes.obj(m, file = dir.resolve(name + ".obj"), points); break;
            case "stl": Meshes.stl(m, file = dir.resolve(name + ".stl"), points, mm, base, tall); break;
            case "godot": GodotProject.write(m, file = dir.resolve(name + "-godot"), points); break;
            case "web": WebPage.write(m, file = dir.resolve(name + ".html"), Math.min(points, 768)); break;
            case "roblox": RobloxModel.write(m, file = dir.resolve(name + ".rbxmx"), studs); break;
            case "heights": Heightmaps.write(m, file = dir.resolve(name + "-heights"), name, size > 0 ? size : Heightmaps.sizeFor(m)); break;
            default: throw new IllegalArgumentException("--to can be minecraft, schem, godot, roblox, web, glb, obj, stl or heights");
        }
        System.out.println("wrote " + file);
    }

    private static void help() {
        System.out.println(String.join("\n",
                "RBI Terrain: real places from open map data.",
                "",
                "  rbiterrain places                         the ready-made areas",
                "  rbiterrain build --place loch-lomond      build one (writes .rbiterrain, a preview PNG and web JSON)",
                "  rbiterrain build --bbox S,W,N,E --name \"My place\"",
                "  rbiterrain make --style highlands --km 4    make up a landscape (also --height --rain --cells --seed --out)",
                "  rbiterrain export FILE --to KIND --out DIR  minecraft, schem, godot, roblox, web, glb, obj, stl or heights",
                "",
                "Export options: --block METRES  --sea METRES  --game FILE.json  --points N  --size N  --studs N  --mm N  --taller N  --caves  --ores  --no-trees  --no-buildings",
                "Build options: --cell METRES  --max CELLS  --out DIR  --cache DIR  --web SIDE  --no-osm  --no-satellite  --no-lidar  --offline",
                "Data: OpenStreetMap (ODbL) and the Terrain Tiles open dataset; credits are written into every export."));
    }
}
