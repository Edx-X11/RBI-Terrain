// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.util.ArrayList;
import java.util.List;

/**
 * Who made the data. Every export, the app, the mod and the site show these: the sources' licences ask for it, and
 * it's right to.
 */
public final class Credits {
    private Credits() {}

    public static final String OSM = "Map data © OpenStreetMap contributors, available under the Open Database Licence (ODbL): https://www.openstreetmap.org/copyright";
    public static final String TERRAIN_TILES = "Elevation from the Terrain Tiles open dataset on AWS (Mapzen and contributors), "
            + "built from SRTM, GMTED2010, ETOPO1, NED, EU-DEM and other public sources; EU-DEM produced using Copernicus data and "
            + "information funded by the European Union: https://registry.opendata.aws/terrain-tiles/";

    public static final String WORLDCOVER = "Ground cover © ESA WorldCover project 2021 / Contains modified Copernicus Sentinel data (2021) processed by ESA WorldCover consortium, CC BY 4.0: https://esa-worldcover.org/";

    /** One of the Scottish laser surveys, in the words it asks for. */
    static String lidar(String words) {
        return "Laser-measured heights: " + words + ". Contains public sector information licensed under the Open Government Licence v3.0: https://remotesensingdata.gov.scot/";
    }

    /** The credit lines for the sources a build used. */
    public static List<String> forSources(boolean elevation, boolean osm) {
        List<String> out = new ArrayList<>();
        if (elevation) out.add(TERRAIN_TILES);
        if (osm) out.add(OSM);
        out.add("Built with RBI Terrain by Maddie/Matta (E_DX), MIT licence: https://github.com/Edx-X11/RBI-Terrain");
        return out;
    }
}
