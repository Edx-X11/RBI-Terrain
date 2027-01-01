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
        if (args.length == 0 || args[0].equals("--help") || args[0].equals("-h")) { help(); return; }
        switch (args[0]) {
            case "places": {
                for (Places.Place p : Places.all())
                    System.out.printf(Locale.ROOT, "%-12s %-18s %.1f x %.1f km  %s%n", p.id(), p.name(), p.box().widthMetres() / 1000, p.box().heightMetres() / 1000, p.about());
                break;
            }
            case "build": build(args); break;
            default: { System.err.println("unknown command: " + args[0]); help(); System.exit(2); } break;
        }
    }

    private static void build(String[] args) throws Exception {
        String place = null, bbox = null, name = null, out = "out", cache = null;
        double cell = 0;
        int web = 512, max = 2048;
        boolean offline = false;
        for (int i = 1; i < args.length; i++) {
            switch (args[i]) {
                case "--place": place = args[++i]; break;
                case "--bbox": bbox = args[++i]; break;
                case "--name": name = args[++i]; break;
                case "--cell": cell = Double.parseDouble(args[++i]); break;
                case "--max": max = Integer.parseInt(args[++i]); break;
                case "--out": out = args[++i]; break;
                case "--cache": cache = args[++i]; break;
                case "--web": web = Integer.parseInt(args[++i]); break;
                case "--offline": offline = true; break;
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
            id = name == null ? "area" : name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
            if (name == null) name = "Area";
        } else throw new IllegalArgumentException("give --place or --bbox");

        Path cacheDir = cache != null ? Paths.get(cache) : Paths.get(System.getProperty("user.home"), ".cache", "rbi-terrain");
        Http http = new Http(cacheDir, !offline, 1100);
        TerrainModel m = new TerrainBuilder(http).cell(cell).maxCells(max).log(System.out::println).build(name, box);
        Path dir = Paths.get(out);
        Files.createDirectories(dir);
        Exports.writePackage(m, dir.resolve(id + ".rbiterrain"));
        Files.write(dir.resolve(id + "-preview.png"), Exports.previewPng(m, 2048));
        Files.write(dir.resolve(id + "-web.json"), Json.write(Exports.web(m, web)).getBytes(StandardCharsets.UTF_8));
        System.out.printf(Locale.ROOT, "heights %.0f to %.0f m, %d buildings, %d roads/rails/rivers%n", m.min(), m.max(), m.buildings.size(), m.ways.size());
        System.out.println("wrote " + dir.resolve(id + ".rbiterrain"));
        for (String c : m.credits) System.out.println("  " + c);
    }

    private static void help() {
        System.out.println(String.join("\n",
                "RBI Terrain: real places from open map data.",
                "",
                "  rbiterrain places                         the ready-made areas",
                "  rbiterrain build --place loch-lomond      build one (writes .rbiterrain, a preview PNG and web JSON)",
                "  rbiterrain build --bbox S,W,N,E --name \"My place\"",
                "",
                "Options: --cell METRES  --max CELLS  --out DIR  --cache DIR  --web SIDE  --offline",
                "Data: OpenStreetMap (ODbL) and the Terrain Tiles open dataset; credits are written into every export."));
    }
}
