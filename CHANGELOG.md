# Changelog

## 0.2.0 (2027-01-01)

RBI Terrain is now a terrain editor with a window of its own.

- **Shape land by hand:** raise, lower, smooth, flatten, roughen, rain, scree, terrace, paint and water, with undo and redo.
- **Make up landscapes:** highlands, rolling hills, mountains, islands, desert or a flat sheet, weathered by simulated rain.
- **Get a real place:** pick from 150 places, search the world, paste coordinates or a map link, or drag the relief map. The sea is filled in now too.
- **See it in 3D:** sun and shadows by the time of day, trees, buildings, contour lines, and a switch between smooth ground and blocks.
- **Export:** Minecraft worlds (1.21 and newer), .schem schematics, glTF and OBJ models, STL for 3D printing, height maps with masks for Unity, Unreal, Godot and Roblox, the .rbiterrain package for Unity and VRChat, and 4K pictures.
- **Your own block looks:** a small JSON file in `~/.rbi-terrain/games` adds another.
- **Runs nearly anywhere:** Windows 7 to 11, 32-bit and 64-bit, Linux, FreeBSD and Mac. It needs no graphics card.
- The command line can `make` and `export` as well as `build`, and now needs only Java 8.

## 0.1.0 (2026-12-15)

- Downloads ride out busy map servers: every mirror is tried again after a rest before a build gives up.
- rbiterrain-core: areas and ready-made places (Loch Lomond, Alexandria, Balloch), metres around the area's centre, Terrain Tiles elevation, OpenStreetMap through Overpass (multipolygons joined, islands kept), land cover, roads, rails, rivers, buildings with heights, lochs laid level.
- Exports: the .rbiterrain package, a shaded relief preview, and the web preview.
- The command line: `places` and `build`.
- terrain.etworks.xyz: Loch Lomond in 3D.
