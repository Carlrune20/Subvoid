# Building blocks

Walls, floors, glass, frames and containers, after CJizzy's concept art. They are in their own section of the creative menu, "Subvoid: Building Blocks".
All are made in `Building.java`. `Structures.java` has the ways in which they stand and open. They have no recipes and drop nothing, like every other block so far.

Some do more than fill space:

| Block | What it does |
| --- | --- |
| Corrugated steel, siding, I-beam, H-column | Run the way they are put down, upright or lying, like logs |
| Concrete pillar, retaining wall, lattice truss, container walls | Stack. Only the lowest has a foot and only the highest a head |
| Vent duct, flanged pipe | Join others of their kind as bends, junctions and crossings. They carry nothing. People do not fit in |
| Bunker embrasure | People can see and shoot through the slit |
| Floor hatch | Right-click opens the lid. People climb through the shaft. It does not close on someone |
| Steel ladder, caged ladder | People climb them. The cage has no way in from the front, so use the plain ladder for the lowest part |
| Grate stairs | Go up one block for each block forward, away from whoever puts them down |
| Container door | One leaf, as high as you stack it, up to eight. Two side by side are a double door. A click opens all of it. Sneak to put a block against it |
| Crates, cases, lockers, racks and safes | Hold things, and some can be locked. See [containers.md](containers.md) |
| Silo segment | A quarter of a round tank two blocks wide. It bulges toward whoever puts it down |
| Cable port | A steel plate with an opening in the middle for a few wires. Nothing bigger fits through |
| Exhaust fan | Turns all the time without power. For a fan on a shaft there is the other one |

## Laboratories, workshops and tunnels

A second set has our own designs for laboratories, workshops, tunnels and old corridors: white panels, blue steel, framed and tied concrete, glazed tiles, floors and vents.
Lane concrete, drain concrete, the cable channel floor, the louvered vent and the framed window run the way that people look who put them down.

Eight of the blocks have small lights in them: the pinlight wall, slot light, skirting light, step light, status light wall, stud floor, edge light floor and the ceiling panel.
They are lights like all others ([lights.md](lights.md)): they need a power wire, and a computer can change their color and brightness. Click one with a wrench to move its wires to the back, the
top or the underside, where nobody sees them. The lists of both are `Building.java` and `LIT_BLOCKS` in `Content.java`.

How strong each is against bullets and blasts is in `data_maps/block/material.json`. Armor and bunker walls are the strongest, then steel and reinforced concrete, then
plain concrete and containers. Glass and gratings are weak.

Pictures of all of them: `./gradlew :mod:runShowcase -Pviews=building -Pshots=/tmp/shots`.
