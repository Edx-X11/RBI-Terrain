# Data and credits

| Data | Source | Licence and credit |
| --- | --- | --- |
| Buildings, roads, rails, rivers, lochs, woods, land use | [OpenStreetMap](https://www.openstreetmap.org/) through the Overpass API (overpass-api.de, overpass.kumi.systems, maps.mail.ru, tried in turn) | Open Database Licence: "© OpenStreetMap contributors" |
| Ground height | [Terrain Tiles](https://registry.opendata.aws/terrain-tiles/) on AWS (Mapzen and contributors), terrarium PNGs | Built from SRTM, GMTED2010, ETOPO1, NED, EU-DEM and others; EU-DEM: "Produced using Copernicus data and information funded by the European Union" |

Every export carries these in `CREDITS.txt` and `terrain.json`. If you publish something made with RBI Terrain (a world, a map, a video), credit OpenStreetMap contributors where people will see it.

## Being polite to the servers

- A User-Agent naming RBI Terrain and its repository
- At least a second between requests to a service, retries that back off on 429 and 5xx
- A disk cache: each tile and each query is fetched once
- The website rebuilds Loch Lomond once a week, from the cache where it can

## More sources later

Land cover from ESA WorldCover, finer UK elevation from open LiDAR, coastlines and sea depth (GEBCO) are on the [[Roadmap]], each with its own credit.
