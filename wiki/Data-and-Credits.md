# Data and credits

| Data | Source | Licence and credit |
| --- | --- | --- |
| Buildings, roads, rails, rivers, lochs, woods, land use | [OpenStreetMap](https://www.openstreetmap.org/) through the Overpass API (overpass-api.de, overpass.kumi.systems, maps.mail.ru, tried in turn) | Open Database Licence: "© OpenStreetMap contributors" |
| Ground height | [Terrain Tiles](https://registry.opendata.aws/terrain-tiles/) on AWS (Mapzen and contributors), terrarium PNGs | Built from SRTM, GMTED2010, ETOPO1, NED, EU-DEM and others; EU-DEM: "Produced using Copernicus data and information funded by the European Union" |
| Ground cover where OpenStreetMap is blank | [ESA WorldCover 2021](https://esa-worldcover.org/) on AWS, every 10 m, read a piece at a time | CC BY 4.0: "© ESA WorldCover project 2021 / Contains modified Copernicus Sentinel data (2021) processed by ESA WorldCover consortium" |

Every export carries these in `CREDITS.txt` and `terrain.json`. If you publish something made with RBI Terrain (a world, a map, a video), credit OpenStreetMap contributors and ESA WorldCover where people will see it.

## Being polite to the servers

- A User-Agent naming RBI Terrain and its repository
- At least a second between requests to a service, retries that back off on 429 and 5xx
- A disk cache: each tile and each query is fetched once
- The website rebuilds Loch Lomond once a week, from the cache where it can

## More sources later

Finer UK elevation from open LiDAR, and sea depth (GEBCO) are on the [[Roadmap]], each with its own credit.
