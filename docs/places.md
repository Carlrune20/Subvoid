# Places in the world

Besides the [warehouses](warehouses.md), the world makes groups of buildings. Everything is on one grid, so nothing overlaps: about one place for every 450 by 450
blocks. New ones appear only in land that nobody has seen yet.

| Place | Strength | What it is | Closest to the middle of the world |
| --- | --- | --- | --- |
| `outpost` | 1 | A hut, a tower and a yard in any order, with two or three guards | Anywhere |
| `station` | 2 | A freight station: a hall, a signal box, a goods shed with a strong room, and trains between them | 300 blocks |
| `plant` | 3 | A power plant that was switched off: turbine hall, cooling tower, control building and a locked store, behind a fence | 600 blocks |
| `base` | 4 | An army behind a wall with towers: command, armory, barracks and a power house, and two to four others. About 20 guards | 900 blocks |
| `lab` | 4 | A white research complex: reception, servers, a bunker with cells and its own energy, and two to four of clean room, greenhouse, quarters and a big dish. The only place on this planet that can have advanced computer parts, and most have none | 1200 blocks |
| `airfield` | 3 | A runway with planes that do not fly: a control tower, a hangar with a locked store, a waiting hall and fuel, and three to five of radar, cargo yard, helipad, a plane in repair and crew quarters | 700 blocks |

With cheats on, `/locate structure subvoid:outpost` finds one, and `/place structure subvoid:outpost` makes one.

## Changing them

`CompoundKind.java` says which pieces each place has and how they stand. The pieces are in `sites/<name of the place>`, and markers, codes and loot work as in the
warehouses. A new folder in `sites` becomes part of the mod by itself. `{mark}` in a text is a letter and a number that belong to the place, as in `Outpost {mark}`.

All but the outpost are a `Street`: lots of 16 by 16 blocks on both sides of a road or a track. A lot is drawn with its front to the south and gets its wires at x = 8 there.
The game turns those on the south side around. A lot can be 32 blocks wide if its name is in the list for that.

A duct under the floor, of `steel_grating_slab` in the upper half, has the power and data wires from piece to piece. In each piece, one lit block stands over a hole in
the duct. It has the `link` markers, because its ports are on its underside. An upright `steel_i_beam` next to the hole takes wires up from the duct.

How often each appears is its weight in `data/subvoid/worldgen/structure_set/places.json`. When the ground does not fit what was chosen, the game tries another place there.
