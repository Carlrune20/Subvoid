# Ruins, tents and old tunnels

Between the [places that someone keeps](places.md) stand small buildings that nobody does, about one for every 230 by 230 blocks. Nobody guards them, their computers and lamps are dark, and there is little in each, but it is where the first gun,
fuel can or spool of wire can come from. Every chest has one to three kinds of things that people would have kept there, and no building materials.

| Building | What people did there | What is left |
| --- | --- | --- |
| `homestead` | Lived on the land, with a porch and a wing | Food, clothes, tools |
| `filling` | Sold fuel, under a round roof | Fuel |
| `relay` | Kept a radio mast, which fell | Wires and parts |
| `checkpoint` | Stopped trucks between walls | Ammo |
| `pumphouse` | Pumped water from a cistern | Tools |
| `garage` | Repaired vehicles over a pit | Tools and machinery |
| `lookout` | Watched the land from stilts | Ammo and food |
| `refuge` | Hid under earth | Food and medicine |
| `tent_signals` | An army had its radios here. Its battery still has some charge, and its two computers run | Electronics and ammo |
| `tent_medical` | An army had its beds here | Medicine |
| `tent_stores` | An army had its crates here | Food, fuel, ammo and tools |

Two of three buildings have a cellar behind a hatch in the floor. What people wanted to keep is down there, behind the door of a cage.

`Wear.java` lets each of them fall apart in its own way: holes in roofs and walls with the pieces below them, broken windows, vines and webs. The seed of the piece decides, so it is the same from every side and from far away.

## Tunnels

The world has no caves. Instead there are old tunnels, about one for every 270 by 270 blocks, at least seven blocks under the ground. Two or three shafts with stairs lead down, under a hut, a shed or an open pit.

- Ways wind and slope between four to five rooms: always a power room, quarters and a store, and one or two of a crossing, a cistern and a workshop. Their walls are of concrete, or of rock that steel holds up.
- Some ways end where the roof came down, with something in front of the rubble that nobody took along. Others are half buried, and people have to crawl.
- It is black there. All lamps are on one line, with a generator that has no fuel and a breaker that is open. Every power room has fuel and wire. One can of fuel lasts five minutes.
- In one or two places the line is torn. Lamps on the far side stay dark until someone mends it: hold red wire, click the last lamp before the gap and then the next one. A note in the power room says so.

## Changing them

- The pieces are `sites/ruin` and `sites/tunnel`, and the [editor](editor.md) opens them. A cellar is called `<building>_cellar` and has a mark `floor` where the floor of the building is.
- `Ruin.java` has the list of buildings and how many have cellars. `Tunnel.java` lays out a tunnel, one room after the other, and `Bore.java` digs the ways between them.
- How often they appear is in `data/subvoid/worldgen/structure_set/ruins.json` and `tunnels.json`. Both keep away from the other places, which needs our own kind of placement (`Apart.java`), because Minecraft's can keep away from only one set.
- What is in them is in `data/subvoid/loot_table/places/ruin_*.json`.

With cheats on, `/locate structure subvoid:ruin` and `/locate structure subvoid:tunnel` find one.
