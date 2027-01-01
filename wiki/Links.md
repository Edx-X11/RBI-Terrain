# Links

Other apps and websites can open a place in RBI Terrain:

```
rbiterrain:56.19,-4.633?km=9&name=Ben%20Lomond
```

| Part | Meaning |
|---|---|
| `56.19,-4.633` | The middle: latitude, then longitude |
| `km` | How wide, 0.5 to 40. Without it, 6 |
| `name` | What to call it, up to 60 letters |

It opens the **Real place** window with everything filled in. Nothing is downloaded until you press **Get this place**, so a link can't do anything by itself.

It works once RBI Terrain is installed with `install.sh` on Linux and FreeBSD, or from the disk image on a Mac. From any terminal, `rbi-terrain "rbiterrain:56.19,-4.633?km=9"` does the same.
