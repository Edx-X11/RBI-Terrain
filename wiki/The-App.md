# The app

## Starting

It opens with a made-up landscape to play with. **New** makes another, **Real place** fetches one from the world, and **Open** takes `.rbiterrain` files and grey height pictures (PNG, white is high). You can also drop a file on the window.

## Real places

Type a name, paste coordinates, or paste a link from OpenStreetMap, Google Maps or Apple Maps. The white square on the map is what you'll get: drag the map under it and set its size. Up to 10 km takes a minute or so; bigger areas come in pieces and can take several. Everything downloaded is kept, so getting the same place again is quick.

## Tools

| Key | Tool | What it does |
| --- | --- | --- |
| Esc | Look | Drag to turn, scroll to zoom |
| 1, 2 | Raise, Lower | Pull up or push down. Raising a loch's bed makes a beach |
| 3 | Smooth | Softens bumps |
| 4 | Flatten | Levels to the height where you started |
| 5 | Roughen | Adds natural bumps |
| 6 | Rain | Washes gullies into slopes |
| 7 | Scree | Lets steep slopes slide |
| 8 | Terrace | Cuts steps |
| 9 | Paint | Changes what covers the ground |
| 0 | Water | Click a hollow to fill it |
| T | Stamp | Puts down a whole peak, ridge, volcano, crater, mesa or glen, or one of your own |
| P | Route | Lays a road, a path or a river along the places you click |

### Routes

Click along the way it should go, then press Enter or double-click. Backspace takes back the last point, and Esc starts again. A road is cut through the rises and banked over the dips so it's never steeper than one in eight, and it crosses a loch on a causeway. A river starts from whichever end is higher.

### Your own stamps

In the Stamp tool, press **Copy one from the land**, put the circle round a hill and click. It's kept in `.rbi-terrain/stamps` in your home folder as a picture: black is the ground, white is the top. Send it to a friend, or put any height picture of your own in that folder and it appears in the list the next time you start.

With a tool in hand, the right mouse button turns the view. `[` and `]` change the brush size, `B` switches between smooth and blocks, W A S D moves, and F1 lists the rest.

## Exporting

**Minecraft world** makes a new world folder and never touches one that's there. Choose your saves folder and it's in the game's list. One metre to a block is life size; land taller than the game allows is squashed unless you turn that off. **Caves** and **Ores** fill the rock below; turn them off for a flat-out building map.

**Unity and VRChat** saves a `.rbiterrain` for the tool in the E_DX listing. **Godot project** makes a folder for Godot 4. In Godot choose **Import**, pick its `project.godot`, then press play. Hold the right mouse button to look, and use W A S D to fly. It makes the ground solid when it starts, so your own player can walk on it.

**Roblox** saves a `.rbxmx` model. In Roblox Studio, drag it into your place, open the command bar (**View > Command Bar**) and run:

```lua
require(workspace["RBI Terrain"]).build()
```

It writes the ground and water as smooth terrain, without buildings. When it's finished you can delete the model. `workspace.Terrain:Clear()` takes the land away again, along with any other terrain in the place.

**Web page** saves one `.html` file with the land inside it. Drag to turn, scroll or pinch to come closer, hold Shift to slide. It loads nothing from the internet, and the credits are under **About this land**.

**Height maps** makes a folder with a `READ ME.txt` of the exact numbers to type into each engine.

## If something goes wrong

Unsaved land is copied once a minute to `.rbi-terrain/recovered` in your home folder. If the app stops without warning, it offers the copy back the next time you open it. Saving or closing properly clears it.

## On an old or small computer

Choose **Quick** detail. Everything is drawn by the processor, and the view lowers its own sharpness while you move to stay smooth. If text is too small or large, start it with `java -Drbiterrain.scale=1.5 -jar RBI-Terrain-<version>.jar`.
