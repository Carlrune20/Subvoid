# The showcase world

A building with a room for everything in the mod: power, lights, gears, moving blocks, computers, microcontrollers, radio, every item, a theater,
an armory, a shooting range, a movement course, and food, medicine and tools. An elevator goes up to the roof, where buttons choose the sky.
Solar tables that follow the sun and two wind turbines with storm brakes stand up there too.

A walkway along the front leads to a second building across a courtyard. It has lockers and safes with codes, every building block with its name,
two IPv4 networks with a router and a firewall, a steam hall with a pool reactor and a simple one, and an arena where guards fight. The courtyard has a
pool with lamps in it, a geothermal plant, and a wall of buttons that lead to the closest generated place of each kind.

The buildings are `sites/showcase.site.json` and `sites/showcase-wing.site.json`, made with the commands of the block editor. The game places them on a flat spot in the hills and adds what a
site cannot hold: signs, items on the walls, crates, targets, command blocks and the steps to the ground. That part is
`mod/src/dev/java/subvoid/dev/Exhibition.java`, and `Wing.java` beside it for the second building.

| To do this | Run |
| --- | --- |
| Make the world, or open it again, and take pictures of every place | `./gradlew :mod:runShowcase -Pviews=map:all -Pshots=/tmp/shots` |
| The same with only some places | `./gradlew :mod:runShowcase -Pviews=map:theater,vault` |

The world is `mod/run/showcase/saves/Subvoid Showcase`. Delete that folder to make it again after a change. To play it elsewhere, copy the folder into
`saves` next to the same version of the mod.

Things to know when you change it:

- Batteries and wires for the lamps are in the space above the ceilings. A slot in the ceiling lets a wire down.
- The antennas on channel 3 join the rooms to the big screen. Every advanced microcontroller has a radio of its own and gets its own channel. On the
  usual one they would all join, and a network drops messages when more than 64 are waiting.
- The lamps around the data switch have no names. The chip beside it reaches each by its pin, such as `/dev/patch.4.7`, and is on no other network.
- The rack has two graphics cards for its three monitors: the big screen shows tty1, the one on the lower right tty2 with `top`, and the one above it tty3.
- Invisible `minecraft:light` blocks keep the corners of the rooms from going black.
- The doors of the wing and its blast gate are pieces of the generated places, from `sites/plant_deep`. The reactors and the well come from `Plant.java`.
- The search for generated places counts in steps of their grid, not in blocks. A large radius takes many minutes.
- Codes: 4821 for the cage and the gun rack, 7319 for the fridge, 90210 for the safe, 2468 for the arena.
