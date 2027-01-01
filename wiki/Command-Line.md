# Command line

The app's own download is the command line too. On Linux and FreeBSD use `rbi-terrain`; elsewhere use `java -jar RBI-Terrain-<version>.jar`.

```
rbi-terrain places
rbi-terrain build --place loch-lomond
rbi-terrain build --bbox SOUTH,WEST,NORTH,EAST --name "My place"
```

## build: a real place

| Option | What it does |
| --- | --- |
| `--place ID` | A ready-made area: `loch-lomond`, `alexandria`, `balloch` |
| `--bbox S,W,N,E` | Any area, in degrees (the order Overpass uses). Copy it from openstreetmap.org's Export page |
| `--name TEXT` | The area's name (also the file name with `--bbox`) |
| `--cell METRES` | Grid spacing. By default the finest that keeps the grid within `--max` cells a side, and never under 1 m |
| `--max CELLS` | The longest side of the grid (default 2048) |
| `--out DIR` | Where the files go (default `out`) |
| `--cache DIR` | The download cache (default `~/.cache/rbi-terrain`) |
| `--web SIDE` | The web preview's resolution (default 512) |
| `--no-osm` | Leave out OpenStreetMap: heights and satellite cover only |
| `--no-satellite` | Leave out ESA WorldCover |
| `--no-lidar` | Leave out the laser-measured heights |
| `--offline` | Use only the cache; fail clearly if something's missing |

It writes `ID.rbiterrain`, `ID-preview.png` and `ID-web.json`.

The ordinary elevation data is about 25 to 30 m apart, so cells finer than that are smooth between the data points. Where Scotland has been surveyed by laser there's real detail down to 1 m; see [[Data and Credits]]. Roads, buildings and water come from OpenStreetMap at full detail whatever the cell size.

## make: a made-up landscape

`rbi-terrain make --style islands --km 3 --out isles.rbiterrain`

| Option | What it does |
| --- | --- |
| `--style NAME` | `highlands`, `hills`, `mountains`, `islands`, `desert` or `flat` |
| `--km N` | How wide it is (default 4) |
| `--height METRES` | Lowest to highest (default 500) |
| `--rain 0-1` | How weathered it is (default 0.5) |
| `--cells N` | Heights along each side, 16 to 8192 (default 1024) |
| `--seed N` | The same number makes the same land |
| `--name NAME` | What to call it |

## export: into a game, an engine or a printer

`rbi-terrain export isles.rbiterrain --to minecraft --out ~/.minecraft/saves --block 2`

| Option | What it does |
| --- | --- |
| `--to KIND` | `minecraft`, `schem`, `godot`, `roblox`, `web`, `glb`, `obj`, `stl` or `heights` |
| `--block METRES` | The size of a block (default 1). Land too tall for the game is squashed to fit |
| `--sea METRES` | The height that becomes the game's sea level |
| `--game FILE.json` | [[Your own blocks|Your-Own-Blocks]] |
| `--caves`, `--ores` | Caves underground, and ores in the rock |
| `--no-trees`, `--no-buildings` | Leave them out |
| `--points N` | The most points along a model's side (default 1024) |
| `--studs N` | How long a Roblox land's longest side is (default 2048) |
| `--size N` | Height map size: 257, 513, 1025, 2049 or 4097 |
| `--mm N`, `--taller N` | A 3D print's longest side, and how much to stretch its height |
