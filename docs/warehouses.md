# Warehouses

Small warehouses stand around the world, about one for every 500 by 500 blocks, in every biome except the high peaks and the shores. New ones appear only in
land that nobody has seen yet. With cheats on:

    /locate structure subvoid:warehouse
    /place structure subvoid:warehouse

## What they are like

| Building | What it has |
| --- | --- |
| Warehouse | An office of two floors, a hall with two to four sections, and a yard with a fence and a gate |
| Container yard | The same office and yard, but containers, a crane and fuel tanks under the open sky instead of the hall |
| Cold store | White walls without windows, with refrigerators, food and medicine |
| Bunker | Heavy walls with slits, low rooms, more soldiers, and harder codes |
| Depot | Two sections of a hall, with its generator inside, and no fence. One of four buildings, and wherever there is no room for more |

The order of the rooms is always the same, so you can learn your way around. What is in each of them is random: racks, containers, a workshop, a deck, a
guardroom, a canteen and so on. The walls of a warehouse are ochre, olive, slate or bare steel, it can face any of four directions, and no two
stacks of crates are the same.

**Power and data** run through the whole building. It comes from two lithium power rigs in a locked-off room of the
office, or from one in the hall of a depot. They are sealed: they keep their charge until someone opens or breaks them, works the breaker, or puts a cable of their own
on the same wires. From then on they last for about ten minutes. The generator next to them is off and has a full tank for ten minutes. A wire that is cut or an
open breaker makes the building dark at once. All lights are on that wire,
and the upper switch at the door to the hall turns off the lights in the hall.

**Codes** belong to one building, and finding them is a puzzle that gets harder with the strength of the building. They are always somewhere on its computers, in
about 60 files that nobody wants to read one by one:

    cat /home/log/* | grep cage

| Strength | Where | What it takes |
| --- | --- | --- |
| 1 | Depot | The computer is open, and one line has the code of the locked container |
| 2 | All others with two sections, but not a bunker | A note in a locker near the computer has its password. The code changed a few times, and only the last one works |
| 3 | Those with three or four sections, and a small bunker | The password is on two notes in two lockers. The password of the computer upstairs is in the files of the one downstairs. A code is written backwards, or half of it is in the log and half in the mail |
| 4 | Larger bunkers | The same, with codes that are both |

The computer on the ground floor has the code of the vault with the weapons, and the one upstairs that of the safe. They also reach the locks:
`echo 4821 > /dev/cage`. [containers.md](containers.md) has the other ways in.

**The vault** has walls, a floor and a roof of armor. Cables get in along the channels of beams, where nobody fits through. Its door has a lock beside it, and does not
move or break until that opens.

**Goods** depend on the kind of crate. No crate is empty, and there are no advanced computer parts in any of them.

| Container | What is in it |
| --- | --- |
| Olive cargo crate | Building materials: concrete, siding, plates, beams, glass |
| Steel storage crate | Wires, cable trays, switches, breakers and lights |
| Rusty cargo crate | Shafts, gears, bearings, chains and pipes |
| Ammunition and medical cases, refrigerators, lockers | What you would expect |

**Guards** are at the gate, in the hall and in the office, but not always at every place. A depot always has its leader. In a warehouse, the leader is upstairs, next to the safe. The safe has the only energy crystals of the building, one or two. The guardroom has an `alarm` script that turns
the lights red when a fight starts. No other guards appear in the world by themselves. See [guards.md](guards.md).

## Where they stand

The game tries places around the middle of a chunk in all four directions and takes the most level one. If the ground rises more than nine blocks there, it
tries a smaller building, and then none. The floor is at the middle height. Hills on the building are taken away, holes under it are filled, and for eight blocks
around it the ground gets a slope that meets the floor.

## Changing them

All pieces are in `sites/warehouse`, and the [block editor](editor.md) opens them. The build exports them into the mod. A new piece needs its name in a list in
`mod/src/main/java/subvoid/mod/places/Plan.java`, and the same size as those that it takes turns with:

| Piece | Size | |
| --- | --- | --- |
| `bay_*`, `stack_*`, `cold_*`, `bunker_*` | 8 × 10 × 15 | A section of a warehouse, a container yard, a cold store or a bunker. `_loading` is behind the gate and `_vault` next to the office |
| `ground_*`, `upper_*` | 9 × 5 × 15, 9 × 6 × 15 | The office. The ceiling of the ground floor is the floor of the upper one |
| `gable_*`, `fence_side` | 1 × 10 × 15, 1 × 7 × 15 | The end of the hall or of the field |
| `yard_*`, `fence` | 8 × 7 × 14, 1 × 7 × 14 | In front of the hall |
| `apron_*` | 8 × 7 × 6 | In front of a depot |

Markers tell the game the rest. A number at the end of a name, as in `parts_2`, only tells them apart.

| Marker | Name | |
| --- | --- | --- |
| `link` | `power`, `data` | The machine that gets a wire from the next piece |
| `link` | `front`, `east` | A cable tray in the wall that those wires go through |
| `loot` | `parts`, `tools`, `fuel`, `food`, `locker`, `safe` | What is in the container here, from `data/subvoid/loot_table/places`. Others get what fits their kind |
| `loot` | `note_cage`, `note_safe`, ... | A locker that can have a note with the password of the computer with that archive. Mark at least two |
| `spawn` | `guard`, `gate`, `leader` | Someone stands here |

A computer with the setting `archive` gets all of its files and its password from the mod. The setting is what its codes open: `cage`, `safe`, `store` or `vault`. The
lock of a cage has `code {code:armory}`, and the others the code of their own name.

Walls of `ochre_siding` get the color of the building. In texts and settings, `{code:armory}` is a code, `{name:a}` a name and `{site}` the name of the building.
The same word gives the same code or name in all of its rooms.

How often they appear is in `data/subvoid/worldgen/structure_set/places.json`, in chunks, together with [all other places](places.md), and in which biomes in the tag `has_structure/warehouse`.
