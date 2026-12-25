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
| Storage crate | Holds 27 stacks. It drops them when it breaks. A site or a loot table can fill it |
| Silo segment | A quarter of a round tank two blocks wide. It bulges toward whoever puts it down |
| Exhaust fan | Turns all the time without power. For a fan on a shaft there is the other one |

How strong each is against bullets and blasts is in `data_maps/block/material.json`. Armor and bunker walls are the strongest, then steel and reinforced concrete, then
plain concrete and containers. Glass and gratings are weak.

Pictures of all of them: `./gradlew :mod:runShowcase -Pviews=building -Pshots=/tmp/shots`.
