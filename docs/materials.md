# Reflections and materials

Water, glass and smooth things mirror what is around them. Every block, Minecraft's own as well, has relief, and shines the way its
material does: steel is smooth, stone is rough, gold gives what it mirrors its own color.

Both have a switch in the list of mods, under Subvoid, Config, and both are part of the world light, which has a switch too.

| Setting | What it does |
| --- | --- |
| Reflections | Water, glass and smooth things as mirrors |
| Reflection steps | How finely they look for things in the picture. Fewer is quicker, more finds thin things far away |
| Clear water | Water with waves and depth instead of its texture. Only together with reflections |
| Materials | Relief and shine on all blocks. Water and glass still mirror without it |
| Material distance | How many blocks away that is drawn |

## What a mirror shows

It shows what is in the picture already. Things behind you or outside the picture are not in it, and at their place there is the sky, with
its clouds, sun and stars, or under a roof the light of the lamps there. People, machines that turn and blocks that are moving are
mirrored, but mirror nothing themselves.

The 48 closest lamps, up to 32 blocks away, also leave a bright spot on everything that is a little smooth. They do that outside the
picture too. A wall between a lamp and a surface keeps the spot away.

## Water

Water has no texture. Waves of many sizes run over it, higher in the open than under a roof, and rain makes it rougher. They bend what
is below, and the sun draws moving bright lines on the ground. The deeper water is, the more of its color it has, which is that of
the biome. Falling water has white streaks that run down. Without reflections, and with Clear water off, water looks as usual.

## Glow through water and glass

Lamps, fuel, control rods and everything else that glows also do so behind water, behind every kind of glass, and behind both. Glass
colors the glow, dark glass weakens it, and water takes away more of it with every block, red first. The frame of a window stops it, and
so does glass that is moving at the moment.

## Changing materials

Nothing is painted for this. The game works the relief out from each texture when a world opens, so it fits any texture pack: brighter
pixels are higher, and worn ones are smoother.

What a texture is made of is in `mod/src/main/resources/assets/subvoid/materials.json`. The first line with a fitting name counts:

- `smooth`: 0 is matte, 1 is a mirror
- `shine`: how much light it mirrors from the front. 0.04 for paint, stone and plastic, 0.5 and more for bare metal
- `relief`: how deep its grooves are, usually 1
- `glass`: whether its clear pixels are glass

Blocks of ours that are not in the list go by `reflectivity` and `roughness` in `data/subvoid/data_maps/block/material.json`. A texture
pack can have a `materials.json` of its own at the same place, whose lines come first.

A texture pack can also bring painted maps in the layout called LabPBR, next to the texture: `iron_block_n.png` for the relief, and
`iron_block_s.png` for how smooth and shiny it is. They replace what the game works out. Their maps for height, shade and glow are not used.

## How it works

`Surfaces.java` makes two pictures with the same places as the picture of all block textures. `Mirror.java` draws the blocks in view once
more with them (`material.fsh`), into a picture that says for each pixel which way it leans, how smooth it is and how it shines. `light.fsh` lights the
relief by the sun and by the lamps nearby. `mirror.fsh` comes last. It follows light through the finished picture, in even steps over the screen, and adds the spots of the lamps that `LampLight.java` lists.
The game draws water with `water.fsh` in place of its own shader for water and glass, `waves.glsl` has the waves, and `light.fsh` bends what is below and lights it. `veil.fsh` decides how much of a glow comes through water and glass.
