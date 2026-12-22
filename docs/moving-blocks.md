# Elevators and big doors

Both are ordinary blocks, glued together and hung on a rope pulley.

1. Build the car or the door out of any blocks. Machines, batteries and wires inside it move along and keep their settings.
2. Glue it. With glue in hand, click two opposite corners of a box. Every block in the box now moves as one. Boxes that share a
   block hold on to each other, so odd shapes take several boxes. Sneak and click a block to remove its glue. Holding glue
   shows the glued boxes near the block you look at.
3. Put a rope pulley straight above any block of it, up to 64 blocks up, with only air between them.
4. Turn the pulley with a motor, by way of a shaft into its back. A faster shaft moves it faster. Weight and riders make it
   harder to turn, and an overloaded motor stalls.
5. Click the pulley to choose between elevator and door.

| | Elevator | Door |
| --- | --- | --- |
| Goes up and down | To the floors of the call panels on its data network | By its own height |
| Orders | A call panel, or `echo 2 > /dev/elevator0` for floor 2 | Any switch or script: `echo 1 > /dev/door0` opens, `echo 0 > /dev/door0` closes |
| Reports | The floor it stands at, or 0 while it moves | 1 if open, 0 if closed |

At a floor, the lowest layer of an elevator lines up with the floor under the call panel.

A meter on the pulley says why it does not move:

- **nothing glued below**: the first block under the pulley has no glue.
- **held back by a wire**: a wire runs from a glued block to something outside.
- **something is in the way**: a block, or someone underneath.
- **glued to something that cannot move**, **glued to its own load**, or **more than 512 blocks**.

In the block editor, `glue x y z x y z` and `unglue x y z` do the same, and the Details panel has buttons for them. A pulley
becomes a door with `setting x y z mode door`. The problem list warns about pulleys that cannot lift and wires that would be cut.

Not there yet: sideways movement, following the shaft without orders, and lights that shine while their blocks are moving. Machines
on board pause during the ride.
