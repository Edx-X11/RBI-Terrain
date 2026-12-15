<p align="center"><img src="site/static/img/icon-256.png" width="96" height="96" alt=""></p>

<h1 align="center">RBI Terrain</h1>

<p align="center">Real places from open map data: the hills, lochs, roads and buildings, for Minecraft, VRChat worlds and the desktop.<br>
<a href="https://terrain.etworks.xyz/"><b>See Loch Lomond in 3D</b></a> · <a href="https://github.com/Edx-X11/RBI-Terrain/wiki">Guide</a></p>

<p align="center">
<a href="https://github.com/Edx-X11/RBI-Terrain/actions/workflows/ci.yml"><img src="https://github.com/Edx-X11/RBI-Terrain/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
<a href="LICENSE"><img src="https://img.shields.io/badge/licence-MIT-3fa6a0" alt="MIT licence"></a>
<img src="https://img.shields.io/badge/Java-21-e7a3ad" alt="Java 21">
</p>

## What it is

RBI Terrain fetches open map data for an area and builds it into terrain: a height grid, what covers the ground (water, woods, fields, towns, roads), and the buildings, roads, railways and rivers as shapes in metres. One engine, several places to use it:

| Part | Status |
| --- | --- |
| **rbiterrain-core**: the engine and command line (Java 21, no dependencies) | Here now |
| **Website**: Loch Lomond in 3D, rebuilt from the live map data every week | Here now |
| **Desktop app**: pick an area on a map, preview it, export a Minecraft world, a Unity package or an .rbicrate | Next |
| **Unity tool** for VRChat worlds: import an area as terrain, roads, water and buildings, from the RBI Hub | After the app |
| **Minecraft mod** (Fabric and NeoForge): walk the real Earth, built as you explore | After that |

## Try it

Download `rbiterrain-<version>.jar` from [Releases](https://github.com/Edx-X11/RBI-Terrain/releases) (needs Java 21) and run `java -jar rbiterrain-<version>.jar places`. Or build it yourself:

```
./gradlew jar
java -jar rbiterrain-core/build/libs/rbiterrain-core-*.jar places
java -jar rbiterrain-core/build/libs/rbiterrain-core-*.jar build --place alexandria
java -jar rbiterrain-core/build/libs/rbiterrain-core-*.jar build --bbox 56.00,-4.60,56.02,-4.56 --name "My bit of the loch"
```

A build writes `NAME.rbiterrain` (the package the Unity tool and the mod read), `NAME-preview.png` (a shaded relief map) and `NAME-web.json` (what the website's 3D view shows). Options: `--cell METRES`, `--max CELLS`, `--out DIR`, `--cache DIR`, `--offline`. The format is described in the [wiki](https://github.com/Edx-X11/RBI-Terrain/wiki/Package-Format).

## In Unity (VRChat)

Add **RBI Terrain** from the E_DX listing in the VRChat Creator Companion (`https://vpm.etworks.xyz/vpm.json`), then
**EDX Assets > Terrain > Import Real Place** and pick a `.rbiterrain` file: you get a Unity terrain with the real
heights, ground cover, a water surface and the buildings. See the [Terrain wiki page](https://github.com/Edx-X11/RBI-Seedgen/wiki/Terrain).

## The data, and who made it

- **Buildings, roads, rivers, lochs, woods and land use:** © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), under the Open Database Licence, through the Overpass API (three public servers, tried in turn).
- **Ground height:** the [Terrain Tiles](https://registry.opendata.aws/terrain-tiles/) open dataset (Mapzen and contributors), built from SRTM, GMTED2010, ETOPO1, EU-DEM and other public sources. EU-DEM was produced using Copernicus data and information funded by the European Union.

Every file RBI Terrain makes carries these credits, and so do the site, the app and the mod. Downloads are polite: a clear User-Agent, a pause between requests, retries that back off, and a disk cache so nothing is fetched twice.

## How it's built

Releases are automatic: raising `rbiterrainVersion` in `gradle.properties` on main builds, tests and publishes that version with its changelog notes.

```
rbiterrain-core/   the engine: areas, projection, elevation tiles, Overpass, rasterising, exports, CLI; tests
site/              terrain.etworks.xyz (the 3D viewer); Loch Lomond is built into it by the Pages workflow
wiki/              the GitHub wiki, published on push
```

Every push compiles with warnings as errors and runs the tests on made-up data, offline. Inspired by [Arnis](https://github.com/louis-e/arnis), [Tellus](https://github.com/Yucareux/Tellus) and [Terrarium](https://github.com/Gegy/Terrarium); RBI Terrain is its own code.

Made by Maddie/Matta (E_DX) for RB Industries. MIT licence.
