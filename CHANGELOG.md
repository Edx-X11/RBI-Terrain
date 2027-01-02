# Changelog

## 0.6.1 (2027-01-02)

Bug fixes, from a night of feeding RBI Terrain broken things:

- A download that stopped halfway was kept as if it was whole, so that place stayed broken until the cache was cleared. It's fetched again now, and half files that older versions kept are replaced.
- Some damaged `.rbiterrain` files opened but couldn't be exported, and some stopped the app from answering. They're refused with a message, or the damaged part is left out.
- "Get this place" did nothing when the area reached over the edge of the map. It says so now.
- Saved files can be read by other people on the same computer, as files normally can, and saving through a link keeps the link.
- Lands called only symbols, or something Windows keeps for itself such as "con", get a name every system allows. From the command line, names in any alphabet work.
- The command line says which numbers and styles it takes when it's given something else.
- A huge picture in the stamps folder no longer uses up all the memory.

## 0.6.0 (2027-01-01)

- **Detailed Scotland:** where the Scottish public sector LiDAR surveys have been, real places with cells of 10 m or less use heights measured by laser every half metre or metre, in place of ones about 30 m apart. The newest survey at each spot is used, and the edges are eased into the ordinary heights. `--no-lidar` turns it off. Much of the Central Belt is covered, Alexandria included; many hills, such as Ben Lomond, aren't yet, and new surveys are picked up as they're published.

## 0.5.0 (2027-01-01)

- **Web page:** saves your land as one file that turns in 3D in any browser, on a phone too, with no internet. Send it to a friend or put it on a website.
- **Roblox:** saves a model that builds your land as smooth terrain, with water and a material for each kind of ground. Drag it into Studio and run one line.
- `make` takes a `--name`.
- A check that opens an exported world in a real Minecraft server and compares every block, for anyone working on the code. It's started by hand.

## 0.4.0 (2027-01-01)

- **Routes:** click along a line to lay a road, a path or a river. Roads are cut and banked so they're never too steep, paths follow the ground, and rivers always run downhill.
- **Your own stamps:** copy any hill from the land and stamp it elsewhere. Stamps are ordinary height pictures, so you can share them, or drop any black and white height picture into `.rbi-terrain/stamps`.
- **Caves and ores** in Minecraft worlds: winding tunnels, deep halls with lava, and ways in from the cliffs. Caves keep well clear of lochs.
- **Satellite ground cover:** where OpenStreetMap is blank, real places now get their woods, fields, bare rock, sand and snow from ESA WorldCover. It works with the map turned off too.
- **Links:** `rbiterrain:56.19,-4.633?km=9&name=Ben%20Lomond` opens the Real place window there, for other apps and websites to use.
- On a Mac, `.rbiterrain` files open with a double-click.

## 0.3.0 (2027-01-01)

- **Stamps:** click to put down a whole peak, ridge, volcano, crater, mesa or glen, at any size, height and angle. Each comes out a little different.
- **Godot projects:** export a folder that opens in Godot 4 and plays straight away, with the land, solid ground, a sun, a sky and a camera to fly about with.
- **Nothing lost:** unsaved land is copied every minute, and offered back if the app or the computer stops without warning.
- **Truer real places:** hills that nobody has drawn on the map now get heather, bare rock or snow to suit their height, slope and latitude, rather than plain grass.
- Models and height map colours use the quieter colours you see in the app, so they no longer come out too bright in an engine.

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
