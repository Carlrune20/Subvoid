# Places in the world

Besides the [warehouses](warehouses.md), the world makes groups of buildings. Everything is on one map of squares, so nothing overlaps: about one place for every 450 by 450
blocks. New ones appear only in land that nobody has seen yet.

| Place | Strength | What it is | Closest to the middle of the world |
| --- | --- | --- | --- |
| `outpost` | 1 | A hut, a tower and a yard in any order, with two or three guards | Anywhere |
| `station` | 2 | A freight station: a hall, a signal box, a goods shed with a strong room, and trains between them | 300 blocks |
| `plant` | 3 | A power plant: two houses with a reactor each, an old turbine hall, cooling tower, control building and a locked store, behind a fence. It feeds the [lines](high-voltage.md) of its group | 600 blocks |
| `base` | 4 | An army behind a wall with towers: command, armory, barracks and a power house, and two to four others. About 20 guards | 900 blocks |
| `lab` | 4 | A white research complex: reception, servers, a bunker with cells and its own energy, and two to four of clean room, greenhouse, quarters and a big dish. The only place on this planet that can have advanced computer parts, and most have none | 1200 blocks |
| `airfield` | 3 | A runway with planes that do not fly: a control tower, a hangar with a locked store, a waiting hall and fuel, and three to five of radar, cargo yard, helipad, a plane in repair and crew quarters | 700 blocks |

With cheats on, `/locate structure subvoid:outpost` finds one, and `/place structure subvoid:outpost` makes one.

## Under the ground

A research complex goes five levels down, and a military base and a power plant four, 10 blocks apart. One of the lots is the way down, and no place has the levels of another one:

- A wide corridor winds from the stairs that come down to those that go on, past open squares. Upper levels are built straight, and the deeper it goes, the more the tunnels wander.
- Narrow corridors lead from it to areas of rooms that belong together, such as offices, living quarters, or everything around the steam generators. Each area has its own color of light.
- The upper levels are bright, with many lamps in every room and corridor. Further down there are fewer, they are weaker, and some are off. See [lumens](lights.md#lumens).
- Rooms are from 8 by 8 to 28 by 12 blocks, and round ones are 20 across. Some are behind other rooms, and most have more than one way in. A level has about 7 to 15 of them.
- Most levels have a lift to the next one besides the stairs, and some have two, but never past the locked door. One is a closed car. The other is an open cage for goods behind glass, whose
  gearing hangs over the people who wait. A click on a panel calls it, and another one sends it on, also from inside.
- Blast doors of whole blocks close corridors, three blocks high. A switch on either side raises and lowers them, and without power the winch does. One place has about four to thirteen of them.
- The door of a room tells what is behind it: glass for offices and rooms where people rest, armor for power, weapons and the reactor, corrugated steel for stores and workshops, and steel plates
  for the rest. They are of whole blocks, slide aside for whoever comes close, and what moves them hangs over them. Small rooms have doors with hinges, or none.
- Offices have tile floors, desks with computers and large windows, and like to lie along a corridor, so that one can look in. About half of their computers are not plugged in.
- Some rooms are there for their machinery. In one, a single motor turns four fans by way of cogwheels and chains, and switches couple the second row and reverse them. In another, a platform on a rope goes up to a loft. In the gear
  shop a store stays shut, because one wheel of its winding gear is missing. A computer there tells where it is.
- The big hall is two levels high. In a research complex a sphere of glass hangs there, in a base a rocket stands there, and in a power plant the reactor. Beside the
  reactor a crane holds a cask, and switches on the floor and on the walkway raise and lower it.

The first level is where people arrived and rested: a reception, a cafeteria, a leisure area, beds and showers. Offices, a meeting room and a gym are on the second.

- Halfway down, the stairs have a locked door. The computer in the office of the second level knows the code, and its password is on paper in the lockers.
- The last room, on the lowest level, has the best loot of the place and its second energy crystal. The computer in the watch room one level above knows the code, and its password is
  hidden in the files of the computer that knows the code of the weapon cage.
- Each level has two rooms with batteries, one of them with generators, and each feeds about half of the level. The hall has batteries of its own. All of one half hangs on one wire,
  which burns above 2000 W.
- The two reactors of a power plant on the ground have nine fuel assemblies and two rows of four turbines each. They make up to 80,000 W together, and as much as the sites of the group need. Their computers work like the one below.
- The reactor under a power plant runs when a player finds it, and looks after itself. Its fuel stands in a pool of water with walls of glass, and control rods hang between it. A service
  on the computer in the hall moves them: deeper the hotter the fuel is, and all the way in when the water gets too hot or runs low. Four turbines drive a dynamo of about 1,800 W, which fills
  the batteries of the pumps and of the drive that holds the rods. Without power the rods fall in. The service writes the numbers to `/home/status`, where the info screens in the
  hall, the control room and the reception get them. `cat /home/start` there says how to do it by hand. See [power plants](power-plants.md#reactor).

## Computers

Every room where someone worked has a computer with about 40 files: mail, a log for each day, and papers that fit the room. `Desk.java` writes them, from the job in the `archive`
setting: `work_office`, `work_front`, `work_kitchen`, `work_science`, `work_machines`, `work_guards`, `work_medical` or `work_gate`. Files that the site has itself stay. Logs are called `cycle-` and the number of the day.

Mail and logs [keep coming](groups.md#while-people-play) while someone is near. `{site}` in a text is what the place is and its name, `{mark}` the name alone, `{area}` where it is and `{group}` who it belongs to.

Each level has its own data wires, and a [router](networks.md) at every way down joins it to the next one. The house with the first stairs also has the router of the ground, with a dish on
its roof for the other places of its group. Outposts, stations, airfields and warehouses have a router and a dish too. What a computer has in `/share` can be fetched from anywhere, and some of it helps with the codes. Every minute or so its computers send a report to the one named `gate-` and the number of the level, in the room with the batteries, which puts
them together in `/home/reports`. The info screens in the reception and the control room get theirs from there. All names are different in one place: `{level}` in a name or a text is
the number of the level.

The setting `software` installs programs, such as `map`.

Info screens are `screen` blocks over a `rack_case` with a script in `/etc/startup`. `letters` at 2 or 3 makes them easy to read from far away.

## Changing them

`CompoundKind.java` says which pieces each place has and how they stand. The pieces are in `sites/<name of the place>`, and markers, codes and loot work as in the
warehouses. A new folder in `sites` becomes part of the mod by itself. `{mark}` in a text is the name of the place, as in `Outpost {mark}`.

Levels under the ground are planned by `Level.java`, from the areas and rooms that `CompoundKind.java` lists. A room in a `_deep` folder can have any size that is a multiple of four, with
a doorway of 2 by 3 blocks in the middle of each side and the `link` markers on a lamp in the middle of its ceiling. Corridors are not pieces: `wide_` and `narrow_` in the same folder are cross
sections for a wall in the north, 4 long. The first row is the wall, the second is what runs along it, the third is the middle, and the game draws them along corridors of any shape.
Where a room has `office_window` in an outer wall, one looks into the corridor or into the window of the next room. If neither is there, the game fills it with the `shut` piece of the
folder, one block wide and three high.
`alcove_` pieces go into widenings, and `square_` pieces into the middle of a square.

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
| `door_` with `armor`, `glass`, `steel` or `shutter`, and `left` or `right` | 4 by 4, 5 high | A sliding door for a doorway in the north wall, which has its machinery in the room. `Doorways.java` chooses it by the room, and takes it only where those blocks are free |
| `door_double`, `door_single`, `door_frame` | 2 by 1, 3 high | Doors with hinges, and an open doorway. Wires to the room go through the `cable_port` on top |
| `gate_`, `gate_slim_` | 8 by 6 and 6 by 6, 10 high | A blast door across a wide or a narrow corridor. What pulls it up is over the ceiling |
| `plug_wall`, `plug_shut` | 2 by 1, 3 high | Two ways to close a doorway that leads nowhere |
