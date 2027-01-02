# Terrain

A new world with the normal world type is our planet: wide lowlands, long mountain ranges with foothills, terraced highlands, a few rivers and lakes, and no oceans.
Worlds from before keep their land.

| Height | What is there |
| --- | --- |
| 320 | Top of the world |
| 150 to 304 | Mountain tops, with snow from about 200 |
| 3 to 60 | Lowlands, hills and valleys |
| 0 | Water in rivers and lakes. It is 63 in Minecraft |
| -52 to -60 | Stone turns into deepslate |
| -128 | Bottom of the world. It is -64 in Minecraft |

| Biome | Where | What is there |
| --- | --- | --- |
| `blue_steppe` | Lowlands | Blueish grass, a few trees and bushes, purple flowers |
| `teal_scrub` | Dry lowlands | Dense teal bushes between patches of sand and stone |
| `blue_forest` | Wet lowlands | Dark blue conifers and ferns. Mist comes and goes |
| `dune_desert` | The driest lowlands | Pale sand in big, bent dunes, with gravel and boulders between them |
| `rocky_desert` | Terraced land | Cliffs with layers of rock, and pillars |
| `highlands` | From 75 | Thin grass, gravel, boulders, a few conifers |
| `high_peaks` | From 175 | Bare rock, snow from about 200 |
| `lakeshore` | Beside rivers and lakes | Gravel, sand and reeds, dark water |

There are no caves. The rock is whole, apart from the levels under big places, the cellars of ruins and [old tunnels](ruins.md#tunnels). No dimension has ores (`neoforge/biome_modifier/no_ores.json`), and Minecraft's animals and monsters only appear from eggs and commands (`NoMobs.java`).
Earth, stone, gravel, sand, the layers of the rocky desert (terracotta), packed mud, andesite and conifer bark have textures of our own in `assets/minecraft/textures/block/`. Villages, temples, mineshafts and strongholds do not appear.

## How it is made

`sim/src/main/java/subvoid/sim/land/Land.java` says how high the ground is at any place, and how broken it is. It is plain math without the game, so it can be
tested and drawn as a map. All sizes, such as how wide a range is, are numbers at its top. `Terrain.java` in the mod hands it to the game.

The rest are data files in `mod/src/main/resources/data/subvoid/`:

- `dimension_type/planet.json`: bottom and top of the world
- `worldgen/noise_settings/planet.json`: height of the water, and what the ground is made of
- `worldgen/density_function/`: how the height becomes solid ground
- `worldgen/biome/`: colors and plants
- `worldgen/configured_feature/` and `worldgen/placed_feature/`: trees, bushes, plants and boulders, and how many there are
- `tags/worldgen/biome/misty.json`: biomes with mist

Which biome lies where is in `data/minecraft/worldgen/world_preset/normal.json`. There `humidity` is how wet the land is, `continentalness` its height
divided by 200, `erosion` whether it has terraces, and `weirdness` whether water is near. A new biome gets a part of these ranges.

To change the bottom or the top, change `min_y` and `height` in the first two and the heights in `above_ground.json`. This needs a new world.

## Pictures

`./gradlew :mod:runShowcase -Pshots=/some/folder "-Pviews=land:4010,-3630,40,-132,-8,cold_blue_dawn,23700" -Pdistance=18` makes a new world and takes a
picture of it. The numbers are x, z, blocks above the ground, the two angles of the view, the sky and the time. Several views are separated by `;`. With
`outpost@` before the numbers they count from the floor in the middle of the closest outpost, and so on for every other structure.
