# Elevators, big doors and sliding doors

All three are ordinary blocks, welded together. A rope pulley lifts elevators and big doors. A door drive slides doors sideways.
Machines, batteries and wires that belong to the welded blocks move along and keep their settings.

## Welding

With the welding tool in hand, click two opposite corners of a box. Every block in the box now moves as one. Boxes that share a
block hold on to each other, so odd shapes take several boxes. Sneak and click a block to remove its welds. Holding the tool shows
the welds near the block you look at.

## Elevators and big doors

1. Build the car or the door out of any blocks, and weld it.
2. Put a rope pulley straight above any block of it, up to 64 blocks up, with only air between them.
3. Turn the pulley with a motor, by way of a shaft into its back. A faster shaft moves it faster. Weight and riders make it
   harder to turn, and an overloaded motor stalls.
4. Click the pulley to choose between elevator and door.

| | Elevator | Big door |
| --- | --- | --- |
| Moves | To the floors of the call panels on its data network | Up by its own height, and back |
| Orders | A call panel, or `echo 2 > /dev/elevator0` for floor 2 | Any switch or script: `echo 1 > /dev/door0` opens, `echo 0 > /dev/door0` closes |
| Reports | The floor it stands at, or 0 while it moves | 1 if open, 0 if closed |

At a floor, the lowest layer of an elevator lines up with the floor under the call panel.

## Sliding doors

1. Build the door out of any blocks, and weld it. Door panels are thin and look the part. Leave room beside it, as wide as the
   door itself.
2. Put a door drive right on top of any block of it, and give it 300 W and a data wire.
3. Click the drive to choose whether the door opens to the left or to the right, as seen from the drive's front.

It takes the same orders as a big door. For a double door, use two drives that open opposite ways.

## When it does not move

A meter on the pulley or drive says why:

- **nothing welded below**: the block under it has no weld.
- **held back by a wire**: a wire runs from a welded block to something outside.
- **something is in the way**: a block or a person.
- **welded to something that cannot move**, **welded to its own load**, or **more than 512 blocks**.

## In the block editor

`weld x y z x y z` and `unweld x y z` do the same as the tool, and the Details panel has buttons for them. A pulley becomes a door
with `setting x y z mode door`, and a door drive opens to the right with `setting x y z slide right`. The problem list warns about
doors without room to open, and about wires that would be cut.

Not there yet: elevators that move sideways, and lights that shine while their blocks are moving. Machines on board pause during
the ride.
