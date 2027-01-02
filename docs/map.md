# The map

`map` shows the land around a computer: height and water, buildings, and the names of areas and sites. It runs on every computer with a screen and on tablets, and nobody has to have been
there before.

It is software on a flash drive, so `pkg install map` puts it on a computer. Some computers in offices have it already.

| Key | What it does |
| --- | --- |
| Arrows | Move |
| `+` and `-`, or the mouse wheel | Zoom. One square is 1 to 32 blocks |
| Click | Go to that place |
| `n` | Go to the next site |
| `l` | Change between the land and its heights |
| `m` | Put a mark in the middle |
| `h` | Back to where the computer is |
| `q` | Leave |

From far out, sites only show the last word of their names, such as `Palisade-23`. `n` shows the whole name below.

Marks are lines in `/home/places` with a name, x and z, such as `camp 120 -340`. `map camp` opens the map there, and so does `map 120 -340`.

**Where am I?** Machines know where they stand. A tablet learns it from the machine it is plugged into, or from a wireless network, and keeps the last place in `/etc/position`.
Without one it starts in the middle of the world.

Someone who uses a computer from another one sees the map in letters, because pictures do not go through the network.

## How it works

`Chart` in the sim asks for a piece of the map, and `Charts.java` in the mod draws it from the same [terrain](terrain.md) that the world is made of. So no chunk has to load, and what players
build is not on it. Pieces are 64 by 64 squares, are drawn in the background, and the last ones are kept. Names come from `Groups.java`, as everywhere else.

`Picture` holds the squares and `Ground` their colors. A new layer, such as pictures from a satellite, is another `Layer` in `Chart` and another picture in `Charts`. Where a computer gets its
position from is one method, `here()`, where a receiver for satellites would go.

Pictures of it: `./gradlew :mod:runShowcase "-Pviews=land:map + + n l@0,0,1,0,20,clear,6000" -Pshots=/tmp/shots`. The letters are the keys that someone presses first.
