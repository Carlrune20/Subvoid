# Health, hunger and medicine

Health and hunger run from 0 to 100, on a display in the lower left corner. The lungs next to them show breath, in percent. The numbers are in
`sim/src/main/java/subvoid/sim/body/Vitals.java`.

Minecraft's own damage, healing and food count five times for players, to match. Animals and monsters keep their usual health.

## Hunger

Full hunger lasts two hours, or about half an hour of sprinting without a break.

| Hunger | Effect |
| --- | --- |
| 60 and up | Wounds heal slowly, starting ten seconds after the last hit |
| Below 60 | Wounds do not heal by themselves |
| 40 and below | Breath for half as long a sprint |
| 20 and below | Breath for a quarter, slower steps, faded colors and shaking hands |
| 0 | Health drops slowly |

Sprinting takes breath, and so does jumping. Those who run out have to rest for a moment.

## Wounds and medicine

Bites, blows, arrows and explosions that cost 10 health or more cause bleeding, which gets worse with more hits, up to three times.
Wounds close by themselves, one step every 45 seconds. Hands shake at 25 health and below.

| Item | Takes | What it does |
| --- | --- | --- |
| Bandage | 3 s | Stops all bleeding |
| Medkit | 5 s | Heals 50. Does not stop bleeding |
| Painkillers | 2 s | Steady hands for three minutes |
| Canned food | 2.5 s | 40 hunger |
| Ration | 3 s | 60 hunger |
| Water bottle | 1.6 s | 10 hunger, and full breath |

A hit interrupts medicine, but not eating and drinking. Which damage can bleed is in the damage type tag `subvoid:causes_bleeding`.

## Death

Everything that someone carries goes into one bag where they died, and a message tells them where that is. The bag cannot be destroyed,
and stays until it is empty. Anyone can open it with a right click, or crouch and right click to take all that fits. Those who fall out
of the world leave it where they last stood. Players come back with full health and 60 hunger.

The game rule `keepInventory` turns bags off.

## Trying things out

`/subvoid body health 20`, `/subvoid body hunger 15` and `/subvoid body bleeding 2` change your own body, for people who may use
commands. In creative mode the body does not matter.

The bag is a very plain test model, until there is concept art.

# Inventory

The inventory of survival mode shows what you wear on the left, and what you carry on the right. The two buttons on the right side switch
between the numbers of your armor and crafting. Below them are bleeding, the time that painkillers still work, and the weight of your
armor and backpacks. Point at an icon to read what it means. Windows too small for it have Minecraft's own inventory.

Crates, lockers, safes and loot bags open in the same look, with what is inside on the left and what you carry on the right.

The creative menu lists its sections on the left, those of the mod first and brighter. The buttons on the right side are the search, your own
inventory with the bin, and saved hotbars. If other mods add more sections than fit, the arrows or the mouse wheel turn the list.

Pictures: `./gradlew :mod:runShowcase -Pviews=screens- -Pshots=/tmp/shots`.

There is no off hand. Its key does nothing, and an item that gets there some other way moves to the inventory.

## Backpacks

A backpack goes in the slot below the rest of the inventory, which then shows what is in it. A right click with one in hand puts it on too,
and swaps it for the one you wear. Everything stays in a backpack that is taken off, dropped or put in a container.

| Backpack | Slots | Weight, empty | Weight, full |
| --- | --- | --- | --- |
| Patrol Pack | 9 | 1 kg | 3.25 kg |
| Recon Pack | 15 | 1.5 kg | 5.25 kg |
| Assault Pack | 21 | 2 kg | 7.25 kg |
| Heavy Rucksack | 27 | 3 kg | 9.75 kg |

Each full slot weighs 0.25 kg, whatever is in it. Weight works like that of [armor](armor-and-melee.md): one percent of your speed for each
kilogram, and more breath for running, climbing and blows. A backpack that you carry in the inventory weighs as much as one that you wear, so
nobody gets far with five full ones. A backpack does not fit in another one.

What you pick up goes in the backpack when the inventory is full. So does what you take out of a container with shift and click. In the
inventory, shift and click moves things from the storage to the backpack and back. In creative mode and in small windows the slots do not show,
but everything else works.

The dead leave their backpack in their bag. Those who empty the bag at once put the backpack on first, if they wear none.

The code is in `Backpacks.java`, `Pack.java` and `BackpackItem.java` in `mod/src/main/java/subvoid/mod/body`, and the sizes and weights are in
`Content.java`.

# Movement

| Key | What it does |
| --- | --- |
| Z | Lie down, and get up again. Jump gets up too |
| Forward and jump, held at a wall | Pull yourself up a ledge |
| Forward or jump, at an upright pipe or a ladder | Climb it |
| Sneak | Let go of a ledge, or hold still on a ladder |

**Lying down.** People who lie are 0.6 blocks high, so they fit through gaps of one block. They crawl slowly, make quiet steps, are
harder for creatures to see, and their hands shake less. Where the ceiling is too low they stay down, and get up once there is room.

**Ledges.** Hands reach 1.3 blocks above the feet, and a jump adds 1.25, so ledges up to two and a half blocks high are in reach. If
there is only room to lie at the top, people end up lying, which is how to get into vents. A climb costs breath and takes longer for
those who are out of it. Falling fast, hands slip off.

**Hands.** Nobody can attack, dig or use what they hold during a climb, or while they move on a ladder. Doors and buttons still work
from a ladder.

The player's own computer moves them at once. The server checks each climb with the same rules, and puts players back when it does
not agree. The code is in `mod/src/main/java/subvoid/mod/body/Movement.java`.

To try it with a slow connection, run `./gradlew :mod:runShowcase -Pshots=/tmp/shots -Pviews=move- -Plag=100`. A real client then runs
an obstacle course with 200 ms of lag, and the log says `COURSE PASS` or `COURSE FAIL` for each part.
