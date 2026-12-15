# The .rbiterrain package (version 1)

A zip. The same area always makes the same file (fixed timestamps), so packages can be compared and cached.

| File | What it holds |
| --- | --- |
| `terrain.json` | `format` ("rbi-terrain"), `version`, `name`, `box` [south, west, north, east], `centre` [lat, lon], `cellMetres`, `width`, `height`, `minHeight`, `maxHeight`, the `landcover` legend, `credits` |
| `heights.f32` | Ground height in metres, little-endian 32-bit floats, row-major, **north row first**, `width` x `height` |
| `landcover.u8` | One byte per cell, same layout: the codes below |
| `features.json` | `buildings`: `ring` (x, y pairs), `height`, `levels`, `type`, `name`, `ground` (lowest ground under it). `ways`: `line`, `kind` (road, rail, waterway), `type` (the OSM highway/railway/waterway value), `width`, `name`, `bridge`, `tunnel` |
| `preview.png` | A shaded relief map, up to 1024 px |
| `CREDITS.txt` | The data credits. Keep them with anything made from the package |

Coordinates in `features.json` are metres from the area's centre: **x east, y north**. Cell (col, row) has its centre at x = -width x cell / 2 + (col + 0.5) x cell, y = height x cell / 2 - (row + 0.5) x cell.

## Land cover codes

| Code | Class | Code | Class |
| --- | --- | --- | --- |
| 0 | grass (default) | 8 | rock |
| 1 | water | 9 | wetland |
| 2 | wood | 10 | heath and scrub |
| 3 | farmland | 11 | road |
| 4 | residential, retail, commercial | 12 | building |
| 5 | industrial, quarry | 13 | rail |
| 6 | park, garden, pitch, golf | 14 | path, track, cycleway |
| 7 | sand, beach, shingle | 15 | cemetery |

Codes never change meaning; new classes get new numbers.
