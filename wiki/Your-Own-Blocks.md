# Your own blocks

Which block is used where is one JSON file. To change it, copy [minecraft.json](https://github.com/Edx-X11/RBI-Terrain/blob/main/rbiterrain-core/src/main/resources/games/minecraft.json) into `.rbi-terrain/games` in your home folder, give it a new `id` and `name`, and edit it. It appears under **Blocks** the next time you open Export.

- `ground`: for each kind of ground, `top` (picked at random from the list, so repeat one to make it commoner), `under`, and `plants` with how often each grows (0 to 1).
- `parts`: water, stone, deep stone, the floor of the world, and a building's walls, windows, roofs and storeys, and the `lava` at the bottom of deep caves.
- `trees`: trunk and leaves, `shape` (`pine` or `round`), the lowest and highest, and each kind's `share`.
- `ores`: each one's `block`, its `deep` version, the lowest and highest y, and its `share` of the rock.
- `minY`, `maxY` and `seaY`: the game's height limits and sea level.

Block names can carry their properties, such as `minecraft:oak_log[axis=y]`, and blocks from mods work too. If a file has a mistake, Export says which file and what's wrong.

The worlds and schematics are in Minecraft's format, so this suits Minecraft, its mods, and anything that reads `.schem`.
