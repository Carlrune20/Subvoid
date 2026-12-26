# Elevators, doors and things that turn

All of them are ordinary blocks, welded together. A rope pulley lifts big doors and platforms, and an elevator pulley takes a car to floors. A door drive slides doors sideways. A
bearing turns walls, hatches, barriers and dishes.
Machines, batteries and wires that belong to the welded blocks move along and keep their settings.

## Welding

The welding tool works like super glue in Create.

- **Weld a box**: click one corner, look at the opposite corner, and click again. The box is shown before you confirm. Its blocks
  must be connected, and its corners less than 24 blocks apart.
- **Cancel**: sneak and click, or put the tool away.
- **Remove a weld**: hit it. The weld you look at lights up.

Blocks in a weld that touch each other move as one. Boxes that share a block hold on to each other, so odd shapes take several
boxes. Lamps, panels, sensors and buttons come along with the block they hang on, welded or not. Each weld wears the tool a little,
and it lasts for 99 welds.

## Turning moves it

Nothing here has a button of its own. It moves when its shaft turns, stops when the shaft stops, and goes back when the shaft turns the
other way. Twice the speed of the shaft is twice the speed of the load. Shafts, gearboxes, gearshifts, cogwheels and motors all couple
straight to it: at the back of a bearing or door drive, and at either end of the drum of a pulley.

To open and close something, put a gearshift between it and the motor, and work the gearshift with a switch, a button, a script or by
hand:

1. Motor, gearshift, and then the door drive, pulley or bearing, in a row.
2. A data wire from a switch to the gearshift. On reverses the shaft, and off lets it turn forward.
3. If on and off are the wrong way around for you, put a pair of cogwheels behind the gearshift. For a door drive, click the drive with a
   wrench instead, so that the door opens to the other side.

A sliding door stops by itself when it is all the way open or closed. For a door on a bearing, let the gearshift turn the shaft by
exactly the right angle. See [gears.md](gears.md#clutch-gearshift-and-brake).

## Rope pulleys: big doors and platforms

1. Build the load out of any blocks, and weld it.
2. Put a rope pulley straight above any block of it, up to 64 blocks up, with only air or water between them.
3. Turn the drum by a shaft at its left or right end. The turning goes through to the other end, so several pulleys in a row lift
   together.

It listens to nothing but that shaft, so it has no data port. One turn moves the load by one block, and a motor without gears by three
blocks a second. It goes up if the shaft turns clockwise for someone who looks at the right end of the pulley, and down the other way.
A motor at the right end lifts, and one at the left end lowers. Weight and riders make it harder to turn, and an overloaded motor stalls.

When the shaft stops, the load settles at the nearest block. It also stops when something is in its way.

## Elevator pulleys: lifts with floors

An elevator pulley hangs and turns like a rope pulley, but goes to floors. Put call panels at the floors, and join them to its data port
at the front. The shaft only gives it strength and speed, whichever way it turns, and the car goes to the floor that someone calls.
A panel at the floor where the car already stands sends it on to the next one, and from the top to the bottom, so a panel that you can reach from inside the car is all it takes to ride.
`echo 2 > /dev/elevator0` sends it to floor 2, and `cat /dev/elevator0` says where it is, or 0 while it moves. The lowest layer of the
car lines up with the floor under the call panel.

## Door drives: sliding doors

1. Build the door out of any blocks, and weld it. Door panels are thin and look the part. Leave room beside it, as wide as the
   door itself.
2. Put a door drive right on top of any block of it, and turn it by the shaft at its back, with a gearshift between.

The first time the shaft turns, the door opens the way it is pushed. It goes as far as it is wide, and comes back when the shaft
reverses. Click the drive with a wrench to choose the side yourself. It needs no power of its own. `cat /dev/door0` says 1 if it is open
and 0 if it is closed. For a double door, use two drives that open opposite ways.

## Bearings: anything that turns

1. Put a bearing on a floor, wall or ceiling. Whatever touches its round plate turns with it, so build there and weld it.
2. Turn it by the shaft at its back. The load makes one turn for each turn of the shaft, the same way around.

A motor alone turns three times a second, which is a lot for a door. A nine-shaft gearbox behind the bearing brings it down to a quarter,
and a second one to a sixteenth. With a gearshift between the motor and one such gearbox, set it to turn 360 degrees for 90
at the bearing, or 1440 with two.

When the shaft stops within two degrees of a quarter turn, the load becomes ordinary blocks again, and its machines and wires work. At
any other angle it hangs there, solid but without a function. The same happens when a block cannot stand that way, such as a ladder or a
computer on its side. If you break the bearing, the load goes to the nearest place where it can stand. `cat /dev/bearing0` says its angle.

It stops when it is about to hit a person or a block, and the shaft slips until the way is free or it turns back. The corners of a door
may clip its frame, so a door can hang right beside it. People who stand on a turntable go around with it. A drawbridge does not rise with
someone on it.

## By hand, when the power is out

A valve wheel or a hand winch turns a shaft for as long as you hold the use button on it, and then finishes the quarter turn it is in. So
one click is a quarter turn. Put it on the end of a shaft, or right on the
end of a pulley or the back of a bearing or door drive. Sneak with an empty hand to turn it the other way.

| | Speed | Strength | People |
| --- | --- | --- | --- |
| Valve wheel | 40 rpm | 480 su | One |
| Hand winch | 20 rpm | 600 su each | Two can turn it together |

What it turns moves like it does with a motor, at the lower speed, and stays where it is when you let go. An elevator goes to the next floor
and stops there. Keep turning for the floor after that.

People never fight a machine. As soon as a motor turns the same shaft, the wheel or winch runs along with it and your pushing does
nothing. If a motor is too short of power to move the load, you take over from it. Part the shaft from the motor with a clutch if the
motor should not hold on to it.

To work something from further away, lead the turning there with shafts or with a chain. See [gears.md](gears.md#chains).

## When it does not move

A meter on the pulley, drive or bearing says why:

- **nothing to move**: there is no block under it, or in front of a bearing. A block without a weld moves alone.
- **held back by a wire**: a wire runs from a welded block to something outside.
- **held back by a chain**: a chain runs from a welded cogwheel or gearbox to something outside.
- **0 rpm**: its shaft does not turn. Look at the motor, the gearshift and the gears between them.
- **something is in the way**: a block or a person. It may still move the other way.
- **welded to a bearing that holds something at an angle**: turn that back first.
- **welded to something that cannot move**, **welded to its own load**, or **more than 512 blocks**.

## In the block editor

`weld x y z x y z` and `unweld x y z` do the same as the tool, and the Details panel has buttons for them. A door drive opens
to one side with `setting x y z slide right` or `left`, and a gearshift turns by an angle with `setting x y z turn 360`. The problem list
warns about doors without room to open, and about wires that would be cut.

Not there yet: elevators that move sideways, arms with a bearing on a bearing, and lights that shine while their blocks are moving.
Machines on board pause during the ride.
