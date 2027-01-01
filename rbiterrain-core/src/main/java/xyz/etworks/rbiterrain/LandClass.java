// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.util.Map;

/**
 * What covers the ground in each cell. The same numbers are used by the Unity tool (terrain layers), the Minecraft
 * mod (surface blocks) and the previews (colours), so they never change meaning: new classes only get new numbers.
 */
public enum LandClass {
    GRASS(0, 0x7fa65a), WATER(1, 0x3f7ea6), WOOD(2, 0x3d6b3a), FARMLAND(3, 0xa7b86a), RESIDENTIAL(4, 0xb7a49b),
    INDUSTRIAL(5, 0x9a8f8f), PARK(6, 0x8cc06e), SAND(7, 0xe0d2a0), ROCK(8, 0x8c8a86), WETLAND(9, 0x6f8f7a),
    HEATH(10, 0x9b7f63), ROAD(11, 0x5b5560), BUILDING(12, 0xc98a7a), RAIL(13, 0x6d6266), PATH(14, 0xc2ab8a),
    CEMETERY(15, 0x8fa57e), SNOW(16, 0xeef2f6);

    private static final LandClass[] BY_CODE = new LandClass[32];

    static { for (LandClass c : values()) BY_CODE[c.code] = c; }

    public final int code;
    public final int rgb;

    LandClass(int code, int rgb) { this.code = code; this.rgb = rgb; }

    /** A quieter colour than the flat map's, for 3D, where sunlight is added on top. */
    public int natural() {
        switch (this) {
            case GRASS: return 0x6d7d52;
            case WATER: return 0x3a6a86;
            case WOOD: return 0x3f5a3b;
            case FARMLAND: return 0xa09a5f;
            case RESIDENTIAL: return 0x8d8875;
            case INDUSTRIAL: return 0x85808a;
            case PARK: return 0x668a4c;
            case SAND: return 0xcbb78a;
            case ROCK: return 0x847d78;
            case WETLAND: return 0x6a7a5c;
            case HEATH: return 0x7c6156;
            case ROAD: return 0x595660;
            case BUILDING: return 0x8a7570;
            case RAIL: return 0x6d625e;
            case PATH: return 0xa08c6b;
            case CEMETERY: return 0x6b7f58;
            case SNOW: return 0xdfe5ec;
            default: return rgb;
        }
    }

    public static LandClass of(int code) {
        return code >= 0 && code < BY_CODE.length && BY_CODE[code] != null ? BY_CODE[code] : GRASS;
    }

    /** The class an OpenStreetMap land feature paints, or null if it doesn't change the ground. */
    public static LandClass forTags(Map<String, String> t) {
        String n = t.getOrDefault("natural", ""), l = t.getOrDefault("landuse", ""), le = t.getOrDefault("leisure", "");
        switch (n) {
            case "water": case "bay": return WATER;
            case "wood": return WOOD;
            case "scrub": case "heath": case "fell": return HEATH;
            case "grassland": case "meadow": return GRASS;
            case "beach": case "sand": case "shingle": return SAND;
            case "glacier": return SNOW;
            case "bare_rock": case "scree": case "cliff": case "rock": return ROCK;
            case "wetland": case "marsh": case "bog": return WETLAND;
            default: break;
        }
        switch (l) {
            case "forest": return WOOD;
            case "farmland": case "farmyard": case "orchard": case "vineyard": case "allotments": return FARMLAND;
            case "meadow": case "grass": case "village_green": case "recreation_ground": return GRASS;
            case "residential": case "retail": case "commercial": case "construction": return RESIDENTIAL;
            case "industrial": case "railway": case "quarry": case "landfill": case "brownfield": return INDUSTRIAL;
            case "reservoir": case "basin": return WATER;
            case "cemetery": return CEMETERY;
            default: break;
        }
        if (t.containsKey("water")) return WATER;
        switch (le) {
            case "park": case "garden": case "playground": case "golf_course": case "pitch": return PARK;
            default: return null;
        }
    }

    /** Which land classes are painted over which: lower first, so roads and buildings end up on top of land use. */
    public int layer() {
        switch (this) {
            case RESIDENTIAL: case INDUSTRIAL: case FARMLAND: case CEMETERY: return 0;
            case GRASS: case PARK: case HEATH: case WOOD: case WETLAND: case SAND: case ROCK: case SNOW: return 1;
            case WATER: return 2;
            case PATH: return 3;
            case RAIL: return 4;
            case ROAD: return 5;
            default: return 6;
        }
    }
}
