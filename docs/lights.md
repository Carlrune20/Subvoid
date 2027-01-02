# Lights

Every electric light can shine in any color. Give it power and it is white. Connect its data port to a computer or a
[microcontroller](microcontrollers.md) and it does what it is told.

| To | Type |
| --- | --- |
| Choose a color by its name | `echo green > /dev/lamp0` |
| Choose any other color | `echo ff8000 > /dev/lamp0`, or `echo 255 128 0 > /dev/lamp0` |
| Choose how bright it is | `echo 40% > /dev/lamp0` |
| Do both at once | `echo amber 40% > /dev/lamp0` |
| Switch it off and on again | `echo 0 > /dev/lamp0`, `echo 1 > /dev/lamp0`. It keeps its color |
| See how it is doing | `cat /dev/lamp0` answers `24 W of 24 W, amber 40%, 2400 lm` |

The names are white, warm, red, orange, amber, yellow, green, cyan, blue, purple, magenta and pink. Write the six digits without a `#`, because the
shell takes everything after a `#` for a comment. An order that a light does not understand changes nothing.

Lights are called after their block, such as `/dev/thin_light_rod0`. `ls /dev` shows them all.

A light that is half as bright takes half the power. It changes at most five times a second, and the last order counts, so a fast script does not slow
the game down. A light remembers its color when the world is saved.

This script lets a beacon and a corridor warn when a door opens:

```
while true; do
  if [ "$(cat /dev/door0)" = 0 ]; then
    echo red > /dev/rotating_hazard_beacon0
  else
    echo green 30% > /dev/rotating_hazard_beacon0
  fi
  sleep 1
done
```

In a [site](editor.md), the settings `color` and `brightness` say how a light starts out. The editor itself shows all lights white.

## Where the wires end

The power port and the data port of a light are right next to each other. When you put a light down, they are on the side that faces you. A flat light has
them at its edge closest to you, on the surface that it is on. If a block is in the way there, they are on the next best side.

Hold a wire and look at the light to see its port. To move both ports, click the light with a wrench. They go to the side you click, or to the edge of a
flat light that is closest to where you click, and two small frames show the place before you do, yellow for power and blue for data. Click the same
side again to send them to the opposite one. That way they can also go behind the light, for wires inside a wall. Wires that are already there follow. They take the shortest way, so bends that you made
are lost. If one of them does not reach the new place, everything stays as it is.

Lights from a [site](editor.md), and those from before this was possible, have their ports in fixed places: under a lamp and an emergency light, behind a
work lantern, and on the left and right of all others. A wrench moves those too.

## Darkness

Where no light from a lamp or the sky comes, it is black, at any brightness in the options and with the world light on or off. Nights under the open
sky keep their light, and it fades on the way into a cave or a building. Night vision works as usual.

## Kinds of lights

| Light | Power | Lumens | Light level | Good for |
| --- | --- | --- | --- | --- |
| Lamp | 60 W | 6,000 | 14 | A room |
| Ceiling Light | 25 W | 4,000 | 13 | Ceilings |
| Ceiling Strip Fixture | 30 W | 5,500 | 14 | Halls and corridors |
| Thin Light Rod | 15 W | 1,500 | 9 | Edges and shelves |
| Standard Light Rod | 30 W | 3,000 | 12 | Walls |
| Frosted Industrial Cube, Reinforced Cage Light | 60 W | 6,000 and 5,400 | 14 | A part of a wall, floor or ceiling |
| Industrial Floodlight | 150 W | 18,000 | 14 | Work outdoors |
| Bulkhead Wall Lamp | 40 W | 2,800 | 12 | Doors and tunnels |
| Caged Hanging Pendant | 50 W | 4,000 | 13 | Hangs from a ceiling |
| Flush Ground Marker | 15 W | 900 | 8 | Paths and landing places |
| Indicator Signal Bar | 10 W | 350 | 6 | Showing what a machine does |
| Rotating Hazard Beacon | 40 W | 1,800 | 11 | Warnings. Its mirror turns while it is on |
| Emergency Light | 10 W | 1,000 | 9 | Shines from its own battery for three minutes when the power fails. It is red until told otherwise |
| Portable Work Lantern | 60 W | 4,500 | 13 | Shines for two hours at full brightness without a wire. Click it to switch it. A wire charges it |
| Lab Ceiling with Lights | 28 W | 4,500 | 13 | A part of a ceiling |
| Lab Wall with Skirting Light, Blue Steel with Slot Light, Concrete with Step Light | 10 to 12 W | 1,000 to 1,200 | 9 | The lowest part of a wall |
| Lab Wall with Pin Lights, Dark Alloy Floor with Stud Lights, Diamond Plate with Edge Lights | 6 W | 500 | 7 | Small lights in walls and floors |
| Bunker Wall with Status Lights | 3 W | 200 | 5 | Showing what a machine does |

All but the lamp and the lantern can stand on a floor or hang on a wall or a ceiling.

## Lumens

A light has a number of lumens, which its item shows. That is how much light it gives off, and the light of all lamps in a room adds up: two lamps make it brighter than one, and a floodlight does
more than three ceiling lights. A light that is turned down to 40% gives off 40% of its lumens.

The light level says how far a light reaches, and never adds up, as in plain Minecraft. Monsters and plants go by the level alone.

A room of 16 by 16 blocks is dim with one Ceiling Strip Fixture, and bright with five.

The first levels [under the ground](places.md#under-the-ground) are bright and the deep ones are gloomy. `CompoundKind.java` says for each level how bright its lamps are, in percent of what the piece says, and how far apart those in
corridors are. Above 100% the lamps get stronger bulbs, which is the setting `bulb`, without needing more power. A lamp with the setting `spare` in a [site](editor.md) is off on levels that have no more than 100%.

## Broken lights

[Bullets](guns.md#lights-and-screens) break lights. A cracked one flickers and a broken one stays dark, until someone clicks it with a wrench.

## Colored light

The light on walls, floors, people and things has the color of the lamps near it, and mixes where they overlap. Screens and charged crystals color their
surroundings too. Lamps, status lights, letters on screens, crystals and the glowing parts of guns have a glow around them. They also glow through [water and glass](materials.md#glow-through-water-and-glass). "Glow strength" in the settings below makes it weaker or stronger, from 0 to 300 percent.

This is part of the world light, which has its switch in the list of mods, under Subvoid, Config. Without it lamps light everything in the same warm white, as in
plain Minecraft, although their glass still has its color, and more lamps do not make a room brighter.

The mod follows the color and the lumens for about 80 blocks to each side and 40 up and down (`LightField.java`, `Lumens.java`), and corrects the picture with them (`lamps.glsl`). What glows is drawn once more into a picture of its own (`Shine.java`), so it stays bright in light of any color.

To make a part of a model glow, give its element `"neoforge_data": {"block_light": 15, "sky_light": 15}`. To give it the color of the light, give its faces
`"tintindex": 0` and paint it in greys.
