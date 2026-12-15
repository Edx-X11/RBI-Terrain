# Command line

Build the jar with `./gradlew jar` (Java 21), then:

```
java -jar rbiterrain-core/build/libs/rbiterrain-core-*.jar places
java -jar rbiterrain-core/build/libs/rbiterrain-core-*.jar build --place loch-lomond
java -jar rbiterrain-core/build/libs/rbiterrain-core-*.jar build --bbox SOUTH,WEST,NORTH,EAST --name "My place"
```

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
| `--offline` | Use only the cache; fail clearly if something's missing |

It writes `ID.rbiterrain`, `ID-preview.png` and `ID-web.json`.

The elevation data is about 25 to 30 m apart in Scotland, so cells finer than that are smooth between the data points. Roads, buildings and water come from OpenStreetMap at full detail whatever the cell size.
