# Far land

Land shows up to 4,096 blocks away, far beyond the render distance, in a simpler shape. No other mod is needed. What nobody visited yet shows what will be there: mountains, rivers, forests, and buildings such as power plants.

Three settings are in the list of mods, under Subvoid, Config:

| Setting | |
| --- | --- |
| Far land | Turns it on and off |
| Distance of the far land | 64 to 512 chunks. 256 is usual |
| Detail of the far land | 50 to 200 percent. At 100 the closest land has cells of 2 blocks, and at 4,000 blocks a cell is 32 blocks wide |

It needs about 100 MB on the graphics card at the usual settings. F3 shows how much it is now. The render distance can be lower than before, because the far land takes over behind it.

## Where it comes from

The server makes it and sends it to players, so everyone sees the same. For each place it takes the first of these that there is:

1. **The chunk as it was when it was last in the game.** The server looks at each chunk once when it is loaded, and again whenever the game saves it because something changed. So a tower that someone builds shows from far away soon after. This is kept in `subvoid_far` in the folder of the world. That folder can be deleted: it fills again as people walk through the world.
2. **A building that will be there.** The game is asked what it would build, in a chunk that is thrown away (`Buildings.java`). Nothing of it is put into the world.
3. **The land as it will be made.** `Land.java` knows the height of every place without chunks, and the rules in `worldgen/noise_settings/planet.json` say what the ground is made of (`Ground.java`). Trees are as many as in the real forest, but each stands somewhere else until someone comes close (`Trees.java`).

Worlds that are not our planet, such as those from before it, only have the first one: there, far land shows where someone was since this was added. The Nether and other places with a ceiling have none.

## How it is made

The land is divided into squares of 64 by 64 cells (`FarKey`, `FarTile` in `sim/src/main/java/subvoid/sim/far/`). A cell is 2 blocks wide in the finest squares, and twice as wide on each of the five levels after that. `FarView` chooses which squares a player
needs. A cell has a height, what its top and its sides are made of, and maybe a roof with air below it, such as the crown of a tree. `FarMesh` turns that into surfaces.

A square that changed is sent again after 3 seconds for the finest level, and after twice as long for each rougher one.

Colors are averages of the textures of the blocks, so resource packs change them too (`FarColors.java`).

## How it is drawn

`FarLand.java` draws it after the sky and before everything else, into a picture with a depth of its own, because one depth picture cannot be exact right in front of the eyes and at 4,000 blocks. Then it is copied into the picture of the world. `far.glsl` helps other shaders to find it:
`sky(at, depth)` says whether nothing but sky is there, and `place` in `shadow.glsl` knows where far land is. A shader needs `FarLand.set(shader)` and the three uniforms of `far.glsl` for that.

Where the game has a chunk ready to draw, the far land leaves room for it.

The sun lights it, but it neither casts shadows nor gets any. Far water mirrors the sky, and nothing else. Haze hides its end, and foggy skies hide more of it. How much is in `haze.glsl`.

## For more trees or other land

The number of trees for each biome is in `Trees.java`, and has to be changed there when `worldgen/placed_feature` changes. Everything else follows the files of the world by itself.
