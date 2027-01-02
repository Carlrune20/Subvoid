# Subvoid

A sci-fi total conversion for Minecraft 1.21.1 on NeoForge.

| Module | Contents | May use Minecraft |
| --- | --- | --- |
| `api` | Shared Bus contracts, material profiles, wire grid, node ids | No |
| `sim` | Power and rotation solvers, shell interpreter, storage faults, mail routing | No |
| `blueprint` | Site project format, `.nbt` writer, validator | No |
| `editor` | 3D block editor, desktop and command line | No |
| `mod` | The NeoForge mod | Yes |
| `catalog` | The block list the editor reads, written by the in-game test run | |
| `sites` | Sites made in the block editor | |

Build with `./gradlew build`. Run the in-game tests with `./gradlew :mod:runGameTest`. See [CREDITS.md](CREDITS.md) for reused
code and [docs/assets.md](docs/assets.md) for the models and textures.

[docs/hardware.md](docs/hardware.md) explains computers made of parts, [docs/terminals.md](docs/terminals.md) the shell they run, and [docs/microcontrollers.md](docs/microcontrollers.md) microcontrollers and tablets.
[docs/map.md](docs/map.md) explains the map.
[docs/wires.md](docs/wires.md) explains wires, [docs/data-switch.md](docs/data-switch.md) the data switch and the meter, [docs/networks.md](docs/networks.md) routers, addresses and mail, [docs/batteries.md](docs/batteries.md) batteries, and [docs/moving-blocks.md](docs/moving-blocks.md) elevators, doors and things that turn, which are welded from ordinary blocks.
[docs/gears.md](docs/gears.md) explains gears, clutches, gearshifts and brakes, and [docs/lights.md](docs/lights.md) lights in any color.
[docs/power-plants.md](docs/power-plants.md) explains power plants, and [docs/high-voltage.md](docs/high-voltage.md) the lines that they feed.

[docs/player.md](docs/player.md) explains health, hunger, medicine, loot bags, backpacks, lying down and climbing.
[docs/skies.md](docs/skies.md) explains the skies and the light on the world, and [docs/materials.md](docs/materials.md) reflections, relief and shine.
[docs/terrain.md](docs/terrain.md) explains the land and how to change it, and [docs/far-land.md](docs/far-land.md) how it shows from far away.
[docs/guns.md](docs/guns.md) explains the guns, their ammo, and what stops a bullet, and [docs/armor-and-melee.md](docs/armor-and-melee.md) armor, pipes and knives. [docs/sound.md](docs/sound.md) explains how rooms and walls change what you hear. [docs/guards.md](docs/guards.md) explains the armed guards, [docs/warehouses.md](docs/warehouses.md) the warehouses that they keep, [docs/places.md](docs/places.md) all other places in the world, [docs/ruins.md](docs/ruins.md) the abandoned buildings, tents and tunnels between them, and [docs/groups.md](docs/groups.md) the groups that they belong to, their names, ranks and mail.

[docs/building.md](docs/building.md) lists the building blocks: walls, floors, glass, ladders and container walls. [docs/containers.md](docs/containers.md) explains crates, lockers, racks and safes, their locks, and the ways into them.

[docs/showcase.md](docs/showcase.md) explains the world that shows everything in one building.

Open the block editor with `./gradlew :editor:run`. [docs/editor.md](docs/editor.md) explains how to use it.

Vehicles are not part of version 1.
