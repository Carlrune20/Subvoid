# Guns

Sixteen guns shoot. The laser pistol, rockets and the heavy sniper can only be carried for now.

| Control | What it does |
| --- | --- |
| Left mouse button | Shoot. The gun loads by itself when you click with an empty one |
| Right mouse button, held | Aim. One click still opens doors and presses buttons in reach |
| R | Reload |
| V | Load another kind of ammo. The old rounds come back |

## Hits

Damage counts out of 100, like the health of players. Minecraft's own creatures have a fifth of that health and take a fifth of the damage.
The head takes double, arms, legs and feet take 70%. [Armor](armor-and-melee.md) stops the bullets of its class. All pellets of one shell count as one hit. Bullets cause bleeding.

Bullets drop, and past their full range they lose damage, down to 35%. Power decides which walls they get through, on the same scale as the
`breach_tier` in `data/subvoid/data_maps/block/material.json`. Minecraft's blocks are judged by the tools they need.

| Power | Gets through |
| --- | --- |
| 1 | Machines, glass |
| 2 | Wood, soil, shafts, and people |
| 3 | Concrete, stone |
| 4 | Steel |

A wall of the same tier as the bullet only lets it through when it is thinner than about 70 cm. One tier more is enough for a whole block, with
part of the damage. Bullets break lights and screens. They do not
break other blocks yet.

## Lights and screens

| Target | What it takes |
| --- | --- |
| Most lights, screens, terminals | One bullet |
| Lights behind bars: Reinforced Cage Light, Bulkhead Wall Lamp, Caged Hanging Pendant, Industrial Floodlight, Flush Ground Marker, Portable Work Lantern | 45 damage, which is three shots of a pistol. They crack first, and flicker until they break |
| Bullet-Resistant Screen | 150 damage from bullets with a power of 4 or more: two shots of the railgun, or five armor-piercing rounds of a marksman rifle. Weaker bullets do nothing to it, and do not get through |

Click a cracked or broken one with a wrench to repair it. Taking it down and putting it up again repairs it too.

- A broken light is dark and takes no power. Its battery, if it has one, keeps its charge. The meter and `cat /dev/lamp0` say `broken`.
- Screens of one display break one by one, and the others go on. When all are broken, the keyboard moves on to the next display of its computer.
- A computer keeps running behind a broken screen, a terminal too. Others can still reach it over the network. A terminal only breaks from the front.
- Walls and floors with lights in them break only on the side where the lights are.
- Lights and screens on moving elevators and doors do not break.

In a [site](editor.md), the block state `glass` is `whole`, `cracked` or `broken`, for places that have seen a fight. The numbers are in `Glass.java` and `Content.java`. Whoever
shoots, `Bullets.damage` is what does this to a block.

## Loading

Loose rounds go straight from the inventory into the gun. The pump shotgun takes them one by one, and shooting interrupts that.
Armor-piercing rounds have 1 more power and 25% less damage. Hollow-point rounds have 1 less power and 30% more damage.

The railgun and the plasma rifle take their shots out of [lithium cells](batteries.md), which stay when they are empty.

Guns do not wear out or jam.

## Parts

The CS-CR3, KD-AR14, CS-AR20, KD-BR7, KD-DM11 and the pump shotgun can have parts on them. For now they only come on the guns of [guards](guards.md), who drop them sometimes.

| Part | What it does |
| --- | --- |
| Laser | 40% less spread from the hip. The line is only there while someone aims |
| Holographic sight | 15% less spread and a little zoom |
| Scope | Three times closer and 40% less spread, but slower to get up |
| Suppressor | Shots are heard up to 16 blocks away instead of 80, without a flash. 10% less range |
| Foregrip | 20% less kick |

They are the component `subvoid:mods`: `/give @s subvoid:cs_cr3[subvoid:mods={fitted:["laser","sight"],laser:65280}]`. Their models are `models/item/mod_*.json`.

## Numbers

All numbers of guns are in `data/subvoid/data_maps/item/gun.json`, and those of ammo in `ammo.json` next to it. Data packs can change them.
A gun without an entry does not shoot. The rules are in `sim/src/main/java/subvoid/sim/arms`.

## Muzzle flash

The flashes are in `textures/entity/muzzle_flash.png`: four rows for small guns, rifles, heavy guns and coil guns, with four pictures each.
Every shot takes another picture, turned at random. The picture can have any size, as long as it keeps four rows and four columns.

## Sounds

Every kind of gun has several recordings of its shot, and never plays the same one twice in a row. They are in `assets/subvoid/sounds/gun`, and `sounds.json` names them. Use mono
and dry recordings, because the game adds the room around them. `gun.<kind>.quiet` is the same gun with a suppressor. A new gun with a kind that is already there needs no new sounds.

Bullets that pass within three blocks of someone can be heard. Shots in the open roll away over the land, and differently between tall walls. More about that is in [sound](sound.md).

## Lag

Your own shots show at once. The client tells the server which moment it saw, and the server checks the shot against where everyone was then,
up to 0.6 seconds back. Others are drawn four ticks behind the server, which is measured by the range in `mod/src/dev/java/subvoid/dev/Range.java`.
The server also checks the rate of fire, the rounds, and where the shooter stands.

## Test target

The test target in the Weapons tab walks to and fro, has 100 health, and shows what hit it. Click it to make it stop or go,
or click it with a piece of armor to dress it in a copy.
Sneak and click to take it away.
