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

## Where the wires end

The power port and the data port of a light are right next to each other. When you put a light down, they are on the side that faces you. A flat light has
them at its edge closest to you, on the surface that it is on. If a block is in the way there, they are on the next best side.

Hold a wire and look at the light to see its port. To move both ports, click the light with a wrench. They go to the side you click, or to the edge of a
flat light that is closest to where you click, and two small frames show the place before you do, yellow for power and blue for data. Click the same
side again to send them to the opposite one. That way they can also go behind the light, for wires inside a wall. Wires that are already there follow. They take the shortest way, so bends that you made
are lost. If one of them does not reach the new place, everything stays as it is.

Lights from a [site](editor.md), and those from before this was possible, have their ports in fixed places: under a lamp and an emergency light, behind a
work lantern, and on the left and right of all others. A wrench moves those too.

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
| Lab Ceiling with Lights | 40 W | 13 | A part of a ceiling |
| Lab Wall with Skirting Light, Blue Steel with Slot Light, Concrete with Step Light | 10 to 12 W | 9 | The lowest part of a wall |
| Lab Wall with Pin Lights, Dark Alloy Floor with Stud Lights, Diamond Plate with Edge Lights | 6 W | 7 | Small lights in walls and floors |
| Bunker Wall with Status Lights | 3 W | 5 | Showing what a machine does |

All but the lamp and the lantern can stand on a floor or hang on a wall or a ceiling.

## Broken lights

[Bullets](guns.md#lights-and-screens) break lights. A cracked one flickers and a broken one stays dark, until someone clicks it with a wrench.

## Colored light

The light on walls, floors, people and things has the color of the lamps near it, and mixes where they overlap. Screens and charged crystals color their
surroundings too. Lamps, status lights, letters on screens, crystals and the glowing parts of guns have a glow around them. They also glow through [water and glass](materials.md#glow-through-water-and-glass). "Glow strength" in the settings below makes it weaker or stronger, from 0 to 300 percent.

This is part of the world light, which has its switch in the list of mods, under Subvoid, Config. Without it lamps light everything in the same warm white, as in
plain Minecraft, although their glass still has its color.

How bright a place is stays up to Minecraft, so monsters and plants see no difference. The mod follows only the color, for about 80 blocks to each side and 40 up and down
(`LightField.java`), and corrects the picture with it (`lamps.glsl`). What glows is drawn once more into a picture of its own (`Shine.java`), so it stays bright in light of any color.

To make a part of a model glow, give its element `"neoforge_data": {"block_light": 15, "sky_light": 15}`. To give it the color of the light, give its faces
`"tintindex": 0` and paint it in greys.
