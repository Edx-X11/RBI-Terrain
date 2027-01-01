# Data and credits

| Data | Source | Licence and credit |
| --- | --- | --- |
| Buildings, roads, rails, rivers, lochs, woods, land use | [OpenStreetMap](https://www.openstreetmap.org/) through the Overpass API (overpass-api.de, overpass.kumi.systems, maps.mail.ru, tried in turn) | Open Database Licence: "© OpenStreetMap contributors" |
| Ground height | [Terrain Tiles](https://registry.opendata.aws/terrain-tiles/) on AWS (Mapzen and contributors), terrarium PNGs | Built from SRTM, GMTED2010, ETOPO1, NED, EU-DEM and others; EU-DEM: "Produced using Copernicus data and information funded by the European Union" |
| Detailed ground height in Scotland | [Scottish public sector LiDAR](https://remotesensingdata.gov.scot/) on AWS (phases 1 to 6 and the national programme), every 0.5 or 1 m, read a piece at a time | Open Government Licence v3.0, with each survey's own Crown copyright line |
| Ground cover where OpenStreetMap is blank | [ESA WorldCover 2021](https://esa-worldcover.org/) on AWS, every 10 m, read a piece at a time | CC BY 4.0: "© ESA WorldCover project 2021 / Contains modified Copernicus Sentinel data (2021) processed by ESA WorldCover consortium" |

Every export carries these in `CREDITS.txt` and `terrain.json`. If you publish something made with RBI Terrain (a world, a map, a video), credit OpenStreetMap contributors and ESA WorldCover where people will see it.

## Being polite to the servers

- A User-Agent naming RBI Terrain and its repository
- At least a second between requests to a service, retries that back off on 429 and 5xx
- A disk cache: each tile and each query is fetched once
- The website rebuilds Loch Lomond once a week, from the cache where it can

## More sources later

LiDAR for England and Wales, and sea depth (GEBCO) are on the [[Roadmap]], each with its own credit.

## How the laser heights are used

Only for cells of 10 m or less, and only where a survey has been; the surveys don't cover all of Scotland. The newest survey with a height at a spot wins. Around the edges the ordinary heights are shifted to meet the survey over about 150 m, so there's no step. If a survey can't be read, would be a very big download, or is nothing like the ordinary heights, RBI Terrain says so and carries on without it. Positions are right to a few metres.
