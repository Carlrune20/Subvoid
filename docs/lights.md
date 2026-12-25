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
| See how it is doing | `cat /dev/lamp0` answers `24 W of 24 W, amber 40%` |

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

## Kinds of lights

| Light | Power | Light level | Good for |
| --- | --- | --- | --- |
| Lamp | 60 W | 14 | A room |
| Ceiling Light | 40 W | 13 | Ceilings |
| Ceiling Strip Fixture | 50 W | 14 | Halls and corridors |
| Thin Light Rod | 15 W | 9 | Edges and shelves |
| Standard Light Rod | 30 W | 12 | Walls |
| Frosted Industrial Cube, Reinforced Cage Light | 60 W | 14 | A part of a wall, floor or ceiling |
| Industrial Floodlight | 150 W | 14 | Work outdoors |
| Bulkhead Wall Lamp | 40 W | 12 | Doors and tunnels |
| Caged Hanging Pendant | 50 W | 13 | Hangs from a ceiling |
| Flush Ground Marker | 15 W | 8 | Paths and landing places |
| Indicator Signal Bar | 10 W | 6 | Showing what a machine does |
| Rotating Hazard Beacon | 40 W | 11 | Warnings. Its mirror turns while it is on |
| Emergency Light | 10 W | 9 | Shines from its own battery for three minutes when the power fails. It is red until told otherwise |
| Portable Work Lantern | 60 W | 13 | Shines for two hours at full brightness without a wire. Click it to switch it. A wire charges it |

All but the lamp and the lantern can stand on a floor or hang on a wall or a ceiling.

## Colored light

The light on walls, floors, people and things has the color of the lamps near it, and mixes where they overlap. Screens and charged crystals color their
surroundings too. Lamps, status lights, letters on screens, crystals and the glowing parts of guns have a glow around them. "Glow strength" in the settings below makes it weaker or stronger, from 0 to 300 percent.

This is part of the world light, which has its switch in the list of mods, under Subvoid, Config. Without it lamps light everything in the same warm white, as in
plain Minecraft, although their glass still has its color.

How bright a place is stays up to Minecraft, so monsters and plants see no difference. The mod follows only the color, for about 80 blocks to each side and 40 up and down
(`LightField.java`), and corrects the picture with it (`lamps.glsl`). What glows is drawn once more into a picture of its own (`Shine.java`), so it stays bright in light of any color.

To make a part of a model glow, give its element `"neoforge_data": {"block_light": 15, "sky_light": 15}`. To give it the color of the light, give its faces
`"tintindex": 0` and paint it in greys.
