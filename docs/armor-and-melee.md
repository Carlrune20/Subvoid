# Armor and melee

## Armor

Every bullet has a power, and every piece of armor a class. Armor of the same class or higher stops most of the bullet. A stronger bullet
goes through with full damage. Armor does not wear out.

| Set | Class | Bullets | Blades and claws | Pipes and fists | Speed | Climbing |
| --- | --- | --- | --- | --- | --- | --- |
| Leather Jacket, with Gas Mask, Sturdy Leggings and Padded Boots | 0 | 40%, but only of rounds with power 0, such as hollow points in a pistol | 50% | 30% | normal | normal |
| Plated Armor, with Welding Visor, Plated Leggings and Plated Boots | 1 | 75% | 70% | 50% | 16% slower, and it rattles | 32% slower |
| Kevlar | 1 | 80% | 50% | 25% | 5% slower | 10% slower |
| Composite | 2 | 80% | 65% | 45% | 12% slower | 24% slower |
| Rifleman | 1 | 80% | 60% | 35% | 8% slower | 16% slower |
| Comms | 1 | 75% | 50% | 30% | 6% slower | 13% slower |
| Vanguard | 2 | 75% | 60% | 40% | 10% slower | 20% slower |
| Breach | 2 | 85% | 75% | 60% | 17% slower, and it can be heard | 34% slower |

The last four belong to the [guards](guards.md). Their visors glow in any color.

Weight also makes running, climbing and
blows cost more breath. Rattling can be heard by others, and makes you easier to notice.

Each piece covers its own part: the helmet the head, the chest piece the body and arms, the rest the legs and feet. Bites and claws of
Minecraft's creatures hit everything at once. Armor does not help against falls, fire, hunger or drowning.

The inventory shows for each piece, and for the whole body, how much of bullets, blasts and blades it stops. Blasts count as blunt hits for
now. The lightning is for insulation, which no armor has yet.

## Melee

Hold the left mouse button to keep swinging. Blows cost breath, and without breath they are slow and weak. They hit slightly to the sides too,
walls stop them, and the same zones count as for bullets.

| Weapon | Damage | Reach | Blows in a second | What else |
| --- | --- | --- | --- | --- |
| Steel pipe | 26 | 3 | 1.1 | Staggers: pushes back, and slows for a moment |
| Wrench | 22 | 2.5 | 1.3 | Sneak and hold the right mouse button to take a machine off, with its item. Click a light, a switch or another [small device](wires.md) to move its ports |
| Crowbar | 24 | 2.8 | 1.3 | Hold the right mouse button to force a door |
| Combat knife | 18 | 2.4 | 2.5 | Quiet. Causes bleeding |
| Machete | 30 | 3 | 1.3 | Causes bleeding |

The crowbar opens the doors in the tag `subvoid:weak_doors`, which are Minecraft's doors and trapdoors, with iron ones, and works on [locked containers](containers.md).

## Numbers and lag

The numbers are in `armor.json` and `melee.json` in `data/subvoid/data_maps/item`, and data packs can change them. The rules are in
`sim/src/main/java/subvoid/sim/arms`. The server checks blows against what the attacker saw, just like shots (see [guns](guns.md)).
