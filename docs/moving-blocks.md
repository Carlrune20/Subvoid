# Elevators, doors and things that turn

All of them are ordinary blocks, welded together. A rope pulley lifts elevators and big doors. A door drive slides doors sideways. A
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

## Bearings

1. Put a bearing on a floor, wall or ceiling. Whatever touches its round plate turns with it, so build there and weld it.
2. Turn the bearing with a motor, by way of a shaft into its back. It turns 10 degrees for each turn of the shaft, so a motor
   without gears opens a door in 3 seconds. Without a shaft you can still push up to 64 blocks by hand.
3. Click the bearing to open and close it. Sneak and click with an empty hand to choose whether it opens to 90, 180 or -90 degrees.

Angles count from where you built the load, clockwise as you look at the plate.

| Order | What it does |
| --- | --- |
| `echo 45 > /dev/bearing0` | Turns to 45 degrees. From -360 to 360, also below 0 for the other way around |
| `echo on > /dev/bearing0`, or 1, or a switch | Opens it |
| `echo off > /dev/bearing0`, or 0, or a switch | Closes it |
| `echo spin > /dev/bearing0` | Turns on and on, the way its shaft turns. Needs a shaft |
| `echo stop > /dev/bearing0` | Holds it where it is |
| `cat /dev/bearing0` | Says its angle |

For exactly one degree, write `1.0`.

At a quarter turn the load becomes ordinary blocks again, and its machines and wires work. At any other angle it hangs there, solid
but without a function. The same happens when a block cannot stand that way, such as a ladder or a computer on its side. If you
break the bearing, the load goes to the nearest place where it can stand.

It stops when it is about to hit a person or a block. The corners of a door may clip its frame, so a door can hang right beside it.
People who stand on a turntable go around with it. A drawbridge does not rise with someone on it.

## By hand, when the power is out

A valve wheel or a hand winch turns a shaft for as long as you hold the use button on it. Put it on the end of a shaft, or right on the
back of a pulley, bearing or door drive. Clockwise is up or open. Sneak with an empty hand to turn it the other way.

| | Speed | Strength | People |
| --- | --- | --- | --- |
| Valve wheel | 40 rpm | 12 N·m | One |
| Hand winch | 20 rpm | 30 N·m each | Two can turn it together |

- **Elevator**: goes to the next floor and stops there. Keep turning for the floor after that. Beyond the last floor it goes as far as
  there is room.
- **Big door, sliding door and bearing**: open or close. No order is needed.
- Whatever it is stays where it is when you let go, even halfway.

A door drive has a socket for a shaft at its back for this. Any shaft that turns moves the door without the 300 W, but only people decide
the direction. A motor there waits for orders like a big door does.

People never fight a machine. As soon as a motor turns the same shaft, the wheel or winch runs along with it and your pushing does
nothing. If a motor is too short of power to move the load, you take over from it. Gears and corner gearboxes between you and the machine can
swap the direction, so if it goes the wrong way, sneak.

To work something from further away, lead the turning there with shafts or with a chain. See [gears.md](gears.md#chains).

## When it does not move

A meter on the pulley, drive or bearing says why:

- **nothing to move**: there is no block under it, or in front of a bearing. A block without a weld moves alone.
- **held back by a wire**: a wire runs from a welded block to something outside.
- **held back by a chain**: a chain runs from a welded cogwheel or gearbox to something outside.
- **no power**: the wire to the drive is cut, or something else on it uses too much.
- **something is in the way**: a block or a person.
- **welded to a bearing that holds something at an angle**: turn that back first.
- **welded to something that cannot move**, **welded to its own load**, or **more than 512 blocks**.

## In the block editor

`weld x y z x y z` and `unweld x y z` do the same as the tool, and the Details panel has buttons for them. A pulley becomes a door
with `setting x y z mode door`, a door drive opens to the right with `setting x y z slide right`, and a bearing opens to another
angle with `setting x y z open -90`. The problem list warns about doors without room to open, and about wires that would be cut.

Not there yet: elevators that move sideways, arms with a bearing on a bearing, and lights that shine while their blocks are moving.
Machines on board pause during the ride.
