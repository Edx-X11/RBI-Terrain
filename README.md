<p align="center"><img src="site/static/img/icon-256.png" width="96" height="96" alt=""></p>

<h1 align="center">RBI Terrain</h1>

<p align="center">Shape real places and made-up ones, then take them into Minecraft, Unity, VRChat, Unreal, Godot, Roblox, Blender, a web page or a 3D printer.<br>
<a href="https://github.com/Edx-X11/RBI-Terrain/releases/latest"><b>Download</b></a> · <a href="https://terrain.etworks.xyz/">See Loch Lomond in 3D</a> · <a href="https://github.com/Edx-X11/RBI-Terrain/wiki">Guide</a></p>

<p align="center">
<a href="https://github.com/Edx-X11/RBI-Terrain/actions/workflows/ci.yml"><img src="https://github.com/Edx-X11/RBI-Terrain/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
<a href="LICENSE"><img src="https://img.shields.io/badge/licence-MIT-3fa6a0" alt="MIT licence"></a>
<img src="https://img.shields.io/badge/Java-8%20or%20newer-e7a3ad" alt="Java 8 or newer">
</p>

<p align="center"><img src="site/static/img/app.webp" width="900" alt="RBI Terrain showing a made-up Highland landscape, with sculpting tools on the left and settings on the right"></p>

## What it does

- **Start from a real place.** Search, paste a map link or drag the map, and get its hills, lochs, roads and buildings from open map data.
- **Or make one up.** Highlands, islands, mountains, desert, hills or a blank sheet, weathered by simulated rain.
- **Shape it.** Raise, lower, smooth, flatten, roughen, rain, scree, terrace, paint, and fill hollows with water. Lay roads and rivers. Stamp down a whole volcano, or a hill you copied from somewhere else.
- **See it smooth or in blocks**, at any time of day.
- **Take it with you:**

| For | You get |
| --- | --- |
| Minecraft: Java Edition 1.21 and newer | A world for your saves folder, with caves and ores, or a `.schem` for WorldEdit |
| Unity and VRChat | A `.rbiterrain` for the E_DX tool, or height maps |
| Godot 4 | A whole project: open it, press play and fly about |
| Roblox | A model that builds smooth terrain with one line in Studio |
| The web | One page with your land in 3D, to send to anyone |
| Unreal and others | 16-bit height maps, a colour picture and a mask for each kind of ground |
| Blender and anything 3D | glTF (`.glb`) or OBJ |
| A 3D printer | A solid STL with a flat base |

<p align="center"><img src="site/static/img/blocks.webp" width="900" alt="The same kind of landscape shown as blocks, with trees"></p>

## Where it runs

Windows 7, 8, 10 and 11 (32-bit and 64-bit), Linux (32-bit, 64-bit and ARM), FreeBSD, and Mac. It draws everything with the processor, so it needs no graphics card or drivers. Get it from [Releases](https://github.com/Edx-X11/RBI-Terrain/releases/latest); the Windows, Mac and 64-bit Linux downloads bring their own Java, and the others use yours (8 or newer).

## From the command line

The same download works in a terminal:

```
rbi-terrain places
rbi-terrain build --place alexandria
rbi-terrain make --style islands --km 3 --out isles.rbiterrain
rbi-terrain export isles.rbiterrain --to minecraft --out ~/.minecraft/saves
```

More in the [guide](https://github.com/Edx-X11/RBI-Terrain/wiki/Command-Line).

## Next

Projects for more engines. After that, a Minecraft mod that builds the real Earth as you walk it. See the [roadmap](https://github.com/Edx-X11/RBI-Terrain/wiki/Roadmap).

## In Unity (VRChat)

Add **RBI Terrain** from the E_DX listing in the VRChat Creator Companion (`https://vpm.etworks.xyz/vpm.json`), then
**EDX Assets > Terrain > Import Real Place** and pick a `.rbiterrain` file: you get a Unity terrain with the real
heights, ground cover, a water surface and the buildings. See the [Terrain wiki page](https://github.com/Edx-X11/RBI-Seedgen/wiki/Terrain).

## Scotland, measured by laser

Small places in Scotland (cells of 10 m or less) come out with their real streets, banks and ditches wherever there's been a public LiDAR survey.

<p align="center"><img src="site/static/img/laser.webp" width="900" alt="Alexandria at 1 m, as shaded ground. On the left, laser heights show streets, a dual carriageway and the river bank. On the right, the ordinary heights are almost smooth."></p>
<p align="center"><sub>Alexandria at 1 m: laser heights on the left, the ordinary ones on the right. Crown copyright Scottish Government, SEPA, Fugro and Scottish Water, Open Government Licence v3.0.</sub></p>

## The data, and who made it

- **Buildings, roads, rivers, lochs, woods and land use:** © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), under the Open Database Licence, through the Overpass API (three public servers, tried in turn).
- **Ground nobody has mapped:** [ESA WorldCover 2021](https://esa-worldcover.org/), CC BY 4.0. © ESA WorldCover project 2021 / Contains modified Copernicus Sentinel data (2021) processed by ESA WorldCover consortium.
- **Ground height:** the [Terrain Tiles](https://registry.opendata.aws/terrain-tiles/) open dataset (Mapzen and contributors), built from SRTM, GMTED2010, ETOPO1, EU-DEM and other public sources. EU-DEM was produced using Copernicus data and information funded by the European Union.
- **Detailed heights in Scotland:** the [Scottish public sector LiDAR](https://remotesensingdata.gov.scot/) surveys, measured by laser from the air every half metre or metre, where there's been one. Each survey's own Crown copyright credit goes into what you make; they're under the [Open Government Licence v3.0](https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/).

Every file RBI Terrain makes carries these credits, and so do the site, the app and the mod. Downloads are polite: a clear User-Agent, a pause between requests, retries that back off, and a disk cache so nothing is fetched twice.

## How it's built

Releases are automatic: raising `rbiterrainVersion` in `gradle.properties` on main builds, tests and publishes that version with its changelog notes.

```
rbiterrain-core/   the engine: map data, landscapes, sculpting, every export, the command line; tests
rbiterrain-app/    the window: the 3D view (drawn by the processor), the tools and the dialogs; tests
packaging/, tools/ the Windows launcher, the Linux and FreeBSD scripts, and what puts the downloads together
site/              terrain.etworks.xyz (the 3D viewer); Loch Lomond is built into it by the Pages workflow
wiki/              the GitHub wiki, published on push
```

Every push compiles for Java 8 with warnings as errors, runs the tests on Java 8 and 21, and starts the app on Windows, Mac and Linux.

```
./gradlew test jar
java -jar rbiterrain-app/build/libs/rbi-terrain-*.jar
```

 Inspired by [Arnis](https://github.com/louis-e/arnis), [Tellus](https://github.com/Yucareux/Tellus) and [Terrarium](https://github.com/Gegy/Terrarium); RBI Terrain is its own code.

Made by Maddie/Matta (E_DX) for RB Industries. MIT licence.
