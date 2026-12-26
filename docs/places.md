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

## Under the ground

A research complex goes five levels down, and a military base and a power plant four, 10 blocks apart. One of the lots is the way down. Every place has other levels: corridors with side
passages, about 15 to 35 rooms, stairs, and one big hall that is two levels high. In a research complex a sphere of glass hangs there, in a base a rocket stands there, and in a power plant the reactor.
The first level is where people arrived and rested: a reception, a cafeteria, a leisure area, beds and showers. Offices, a meeting room and a gym are on the second.

- Halfway down, the stairs have a locked door. The computer in the office of the second level knows the code, and its password is on paper in the lockers.
- The last room, on the lowest level, has the best loot of the place and its second energy crystal. The computer in the watch room one level above knows the code, and its password is
  hidden in the files of the computer that knows the code of the weapon cage.
- Each level has its own room with batteries and generators, and the hall has its own batteries too. All of one level hangs on one wire, which burns above 2000 W.
- The reactor under a power plant runs when a player finds it, and looks after itself. It has eight fuel rods, each with water channels around it, so it stays cold even with its control rods
  all the way out. They are 80 percent out. Two pumps run, and one of them is enough. The hall takes the power, and its batteries keep the pumps going. A service on the computer in the hall
  drops the control rods when water runs low, and opens the vent when there is too much steam. It writes the numbers to `/home/status`, where the info screens in the hall, the control room
  and the reception get them. `cat /home/start` there says how to do it by hand. Fuel lasts about two and a half hours while somebody is near. See [power plants](power-plants.md#reactor).

## Computers

Every room where someone worked has a computer with about 40 files: mail, a log for each day, and papers that fit the room. `Desk.java` writes them, from the job in the `archive`
setting: `work_office`, `work_front`, `work_kitchen`, `work_science`, `work_machines`, `work_guards`, `work_medical` or `work_gate`. Files that the site has itself stay.

Each level has its own data wires, and a [router](networks.md) at every way down joins it to the next one. The house with the first stairs also has the router of the ground, with a dish on
its roof for other places. What a computer has in `/share` can be fetched from anywhere, and some of it helps with the codes. Every minute or so its computers send a report to the one named `gate-` and the number of the level, in the room with the batteries, which puts
them together in `/home/reports`. The info screens in the reception and the control room get theirs from there. All names are different in one place: `{level}` in a name or a text is
the number of the level.

Info screens are `screen` blocks over a `rack_case` with a script in `/etc/startup`. `letters` at 2 or 3 makes them easy to read from far away.

## Changing them

`CompoundKind.java` says which pieces each place has and how they stand. The pieces are in `sites/<name of the place>`, and markers, codes and loot work as in the
warehouses. A new folder in `sites` becomes part of the mod by itself. `{mark}` in a text is a letter and a number that belong to the place, as in `Outpost {mark}`.

All but the outpost are a `Street`: lots of 16 by 16 blocks on both sides of a road or a track. A lot is drawn with its front to the south and gets its wires at x = 8 there.
The game turns those on the south side around. A lot can be 32 blocks wide if its name is in the list for that.

A duct under the floor, of `steel_grating_slab` in the upper half, has the power and data wires from piece to piece. In each piece, one lit block stands over a hole in
the duct. It has the `link` markers, because its ports are on its underside. An upright `steel_i_beam` next to the hole takes wires up from the duct.

How often each appears is its weight in `data/subvoid/worldgen/structure_set/places.json`. When the ground does not fit what was chosen, the game tries another place there.

`Deep.java` lays out the levels, and `CompoundKind.java` lists the rooms of each. The pieces are in `sites/lab_deep`, `sites/base_deep` and `sites/plant_deep`, and every level has a grid of 16 by 16 blocks:

| Pieces | Size | What they are |
| --- | --- | --- |
| Rooms and `stairs` | 16 wide, 7 high (`stairs` 18) | They have a doorway in the middle of all four sides, at 7 and 8 and up to three blocks high, so they fit anywhere and in any direction. A lamp in the middle has the `link` markers |
| `hall` | 32 wide, 20 high | Doorways as in four rooms, on two levels. The link is near the south wall |
| `hub`, `arm`, `nook` | 8 by 8, and 8 by 4 | The middle of a corridor, a side that goes on, and a side that ends. The style and a number are in the name |
| `door`, `plug_wall`, `plug_shut` | 2 by 1, 3 high | A door for a doorway, and two ways to close one that leads nowhere |
