# Terrain

A new world with the normal world type is our planet: wide lowlands, long mountain ranges with foothills, terraced highlands, a few rivers and lakes, and no oceans.
Worlds from before keep their land. Biomes come next. For now there is one, with blueish grass.

| Height | What is there |
| --- | --- |
| 320 | Top of the world |
| 150 to 304 | Mountain tops, with snow from about 220 |
| 3 to 60 | Lowlands, hills and valleys |
| 0 | Water in rivers and lakes. It is 63 in Minecraft |
| -52 to -60 | Stone turns into deepslate |
| -118 | Lava fills the caves below this |
| -128 | Bottom of the world. It is -64 in Minecraft |

Caves and ores are Minecraft's. Villages, temples, mineshafts and strongholds do not appear.

## How it is made

`sim/src/main/java/subvoid/sim/land/Land.java` says how high the ground is at any place, and how broken it is. It is plain math without the game, so it can be
tested and drawn as a map. All sizes, such as how wide a range is, are numbers at its top. `Terrain.java` in the mod hands it to the game.

The rest are data files in `mod/src/main/resources/data/subvoid/`:

- `dimension_type/planet.json`: bottom and top of the world
- `worldgen/noise_settings/planet.json`: caves, height of the water, and what the ground is made of
- `worldgen/density_function/`: how the height becomes solid ground
- `worldgen/biome/`: colors, plants, ores and animals

To change the bottom or the top, change `min_y` and `height` in the first two and the heights in `above_ground.json`. This needs a new world.

## Pictures

`./gradlew :mod:runShowcase -Pshots=/some/folder "-Pviews=land:4010,-3630,40,-132,-8,cold_blue_dawn,23700" -Pdistance=18` makes a new world and takes a
picture of it. The numbers are x, z, blocks above the ground, the two angles of the view, the sky and the time. Several views are separated by `;`.
