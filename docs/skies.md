# Skies and light

Twenty skies take turns over the overworld, five each for dawn, day, dusk and night. A day shows one dawn, two day skies, one dusk and two nights.
One fades into the next within a minute. Every sky has its turn before one comes again, and everyone on a server sees the same one.

| Dawn | Day | Dusk | Night |
| --- | --- | --- | --- |
| `sulphur_dawn` | `overcast_ash` | `ionic_storm` | `nebula_night` |
| `rust_dawn` | `low_sun` | `dust_strata` | `crimson_veil` |
| `cold_blue_dawn` | `clear_haze` | `blood_dusk` | `aurora_night` |
| `violet_dawn` | `toxic_noon` | `green_dusk` | `broken_night` |
| `pale_fog` | `rain_front` | `ember_dusk` | `black_storm_night` |

`/subvoid sky ionic_storm` keeps one sky, and `/subvoid sky auto` lets the time decide again. The sun stays where the time puts it, so choose a fitting one
with `/time set`: 23600 for dawn, 9000 for day, 12100 for dusk and 18000 for night.

## How a sky is made

Nothing is a painted picture. A shader draws colors, clouds, sun, moon, stars, nebulas and auroras from a list of colors and numbers, so clouds drift and
skies can blend. Each sky is a file in `mod/src/main/resources/data/subvoid/subvoid/sky/`, and data packs can change them or add more. The names are in
`sim/src/main/java/subvoid/sim/sky/SkyPart.java`. What a file leaves out gets the usual value. A new sky joins the turns by itself.

No turn of a sky looks quite like the last one. Each has more or fewer clouds, a stronger or weaker sun and a clearer or fainter nebula (`SkyWeather.java`).
In skies with `sun_breaks`, the clouds in front of the sun open for about a minute every few minutes, and the ground gets brighter with them.

Clouds have four forms that can be mixed: `cloud_heaps`, `cloud_fibers`, `cloud_waves` and `cloud_pouches`. `sun_strength` is how bright the sun is, and
`sun_ring` a ring of light around it. By day a nebula stands across from the sun and pales while the sun is high and strong. Clouds pass in front of it.

A sky that a command keeps has no such changes, except for the sun that breaks through.

Rain closes the clouds and takes the color out of any sky.

## Light on the world

Light under the open sky has the color of the sky. The sun, and the moon at night, light what they reach and cast shadows from blocks. Light falls through
windows, shows in dusty air, and [far land](far-land.md) fades into the haze of the sky behind it. Lamps light their surroundings in [their own color](lights.md). The sun never climbs above 52 degrees.

Players, animals and blocks that are moving, such as doors and elevators, do not cast these shadows yet.

Shadows are drawn from two pictures: a sharp one for the 20 blocks around the camera, about 100 pixels for every block, and one for everything further away.

The switch for all this, the distance of the shadows and their sharpness are in the list of mods, under Subvoid, Config. Turn the world light off on a slow computer, or when a shader
pack such as one for Iris is on. The skies work without it.

The numbers of the sky are in `mod/src/main/resources/assets/subvoid/shaders/core/sky.fsh`, the light in `air.fsh` and `light.fsh` next to it.
