# Gears and shifting

A motor turns a shaft at 180 rpm, clockwise for someone behind it. A gearshift reverses that, and gears make it faster or slower.
Everything on the shafts takes **stress units** (su): what it needs for each rpm, times its speed. A motor gives up to 3,600 su, and two
motors on the same shafts give twice that. If the machines together need more, everything stalls. Gears do not change how much there is, so a
fan that turns twice as fast takes twice the stress.

| | Takes, in su per rpm | At 180 rpm |
| --- | --- | --- |
| Fan | 8 | 1,440 su |
| Bearing | 2, and 0.1 for each block it turns | 360 su and 18 for each block |
| Door drive | 2, and 0.1 for each block of the door | 360 su and 18 for each block |
| Rope or elevator pulley | 2, 0.15 for each block and 4 for each rider | 360 su, 27 for each block and 720 for each rider |

The last three take only 0.5 su per rpm while they rest. Point a meter at anything that turns to see its speed and the stress on its
shafts, such as "180 rpm, 540 of 3,600 su, turning". You also see it: every shaft, wheel and drum turns just as far as the shaft that drives it.

There are two families of toothed wheels. **Cogwheels** are big and go on shafts in the open. **Gears** are about a quarter of their size
and go on the thin shafts inside gearboxes. Neither fits where the other goes.

## Cogwheels

Click a bare shaft with a cogwheel to put it on, or put it down anywhere without a shaft. Then it stands on a short axle of its own, which
turns whatever is at its ends like a shaft does. Click a cogwheel with an empty hand to take it back.

| Cogwheel | Teeth | Turns with |
| --- | --- | --- |
| Small | 12 | A small one right beside it, at the same speed, and a large one at a diagonal |
| Large | 24 | A small one at a diagonal, which turns twice as fast |

Two cogwheels that mesh turn opposite ways. Their shafts have to be parallel, and they have to be in the same plane.

Click a cogwheel with another in your hand, and the new one goes where the two mesh, on the side that you point at. A blue outline shows
the place first. Click the end of the axle, or sneak, to put it down like any other block.

## Chains

A drive chain ties two toothed wheels together over a distance of up to 16 blocks, like a belt. It runs on cogwheels and on the gears
inside gearboxes, and one end can be on either. A bare shaft does not hold a chain, so put a cogwheel on it first.

1. Click one wheel with the chain, and then the other. A blue line shows that it fits, and a red one that it does not.
2. Click either wheel with an empty hand to take the chain back. Click once more to take the wheel.

Both wheels turn the same way. A big wheel that drives a small one makes it faster, and a small one that drives a big one makes it slower
and stronger, by the number of their teeth. From a large cogwheel (24 teeth) to a small one (12) the speed doubles. The chain pulls at the
teeth like another wheel does, so the limits under [Tiers](#tiers) count here too.

The wheels have to be parallel and side by side, but the chain may go straight, up or at any slope. Nothing solid may be in its way. A
block that gets in later makes it snap and drop. Each wheel holds one chain. The chain does not carry items.

In a gearbox:

- A chain from outside goes in through a side whose [panel](#panels) is off, to any gear there, so turning can also come in or go out that way.
- A chain can also tie two gears in the same nine-shaft gearbox, if both are at the back or both in front, they do not touch, and no other
  gear is between them.

## Tiers

The force on a gear's teeth grows with the stress for each rpm, and is higher on a small gear. Too much of it grinds the teeth off, faster the
further it is over the limit. A gear without teeth turns nothing. Two worn gears of the same kind make a better one in the crafting
grid.

| Most stress, in su per rpm | Small gear | Medium gear | Large gear | Small cogwheel | Large cogwheel |
| --- | --- | --- | --- | --- | --- |
| Basic | 20 | 30 | 40 | 30 | 60 |
| Industrial | 40 | 60 | 80 | 60 | 120 |
| Military | 80 | 120 | 160 | 120 | 240 |
| Advanced | 160 | 240 | 320 | 240 | 480 |

One motor cannot hurt a pair of basic ones. It can once they slow it down a second time.

## Filling a gearbox

The nine-shaft gearbox and the corner gearbox come empty. Both turn their open front to you when you place them, also up or down. A blue
outline shows which place you point at.

1. Click a place with a shaft to put it there.
2. Click the shaft with a gear to put it on.
3. Click with an empty hand to take a gear out, and then its shaft.

| Gear | Teeth | Turns with, on the shaft beside it |
| --- | --- | --- |
| Small | 8 | A large gear, which turns half as fast |
| Medium | 12 | Another medium gear, at the same speed |
| Large | 16 | A small gear, which turns twice as fast |

## Panels

Each side of a gearbox can have a panel. Click a side with a wrench to take its panel off, and once more to put it back. A new nine-shaft
gearbox has all but the front one, and a new corner gearbox has them on its four sides with shafts.

- Chains and hands do not go through a panel. If a chain does not fit, take off the one in its way.
- A panel cannot go back while a chain runs through there.
- Shafts go through a hole in the panel, so it can always be closed around them. Sneak and click with the wrench to take the whole box
  down.

## Nine-shaft gearbox

This one changes the speed. It has nine places for shafts, in three rows of three.

- Turning comes in at the back in the middle and goes out at the front in the middle, or the other way. These two short shafts are always
  there, but do not touch each other. Gears on the shafts around them have to connect them.
- Each shaft has room for two gears, one at the back and one in front, and they turn together. Point at the half where you want one. If it
  does not fit there, it goes to the other half.
- Gears on neighboring shafts mesh if both are at the back or both in front. They only reach up, down, left and right.
- Gears that would have to turn at two speeds at once jam everything connected to them.

With one more shaft, on any side of the middle, these are the speeds:

| Middle, back | Other shaft, back | Other shaft, front | Middle, front | Speed at the front |
| --- | --- | --- | --- | --- |
| Small | Large | Small | Large | A quarter |
| Medium | Medium | Small | Large | Half |
| Medium | Medium | Medium | Medium | The same |
| Medium | Medium | Large | Small | Double |
| Large | Small | Large | Small | Four times |

The front always turns the same way as the back. For reverse, use a gearshift or a pair of cogwheels. For more than four times, put two
gearboxes in a row.

A computer reads the speed of the front shaft and the load in percent: `cat /dev/gear_case0` answers `45 10`.

## Corner gearbox

This one takes turning around corners. It is open at the front and back, and has a place for a shaft on each of the other four sides. Put it
down while you look at the floor, and the four sides are the four directions around it.

- The gear on each side meshes with those on the two sides next to it. Any two sizes mesh here, so a large and a small one also double or
  halve the speed.
- Two gears across from each other have to be the same size, and turn opposite ways. They only turn each other through one of the sides
  between them.
- A side without a gear does not turn.

## Clutch, gearshift and brake

All three sit between two shafts, one at the front and one at the back. Click to work the lever, or give them a data wire.

| | What it does | By hand | By computer |
| --- | --- | --- | --- |
| Clutch | Connects its two shafts. If the far side is too heavy it slips, so that the motor keeps turning, and tries again every two seconds | Click | `echo 1 > /dev/clutch0`, or 0 to part them |
| Gearshift | Turns its front shaft backward while it is activated, and forward while it is not, always at the speed of its back shaft | Click | `echo 1 > /dev/gearshift0` to reverse, or 0 for forward. `echo turn 90 > /dev/gearshift0` turns its front shaft by exactly 90 degrees and stops, and `echo turn 0 > /dev/gearshift0` stops it where it is |
| Brake | Holds its shaft against up to 100 su per rpm | Click | `echo 1 > /dev/brake0`, or 0 to let go |

They report the same numbers they take. A clutch that slips reports `slipping`. A switch on the same data wire works all three.

A gearshift alone opens and closes sliding doors and pulleys, which stop at the end by themselves. For something on a bearing, click the
gearshift with a wrench to choose how far it turns: 90, 180, 360, 720 or 1440 degrees, or on and on. Then it turns its front shaft
that far backward when it is activated, turns it back when it is not, and stands still in between.

## In the block editor

`setting x y z gear basic_large_cogwheel` puts a cogwheel on a shaft.

`setting x y z chain 0 4 0` puts a chain on a cogwheel, to the one four blocks above it. It is enough to set one end. For a gear in a
gearbox, write its place: `chain 0 4 0 1b` leads to one in the gearbox up there, `chain 1b 0 -4 0` starts at one, and `chain 1f 0 0 0 5f`
ties two in the same gearbox. Semicolons go between several chains.

`setting x y z gears 5b:basic_small 2b:basic_large 2f:basic_small 5f:basic_large` fills a nine-shaft gearbox (`gear_case`). Places are
numbered from 1 at the top left to 9 at the bottom right as seen from the front. `b` is the back and `f` the front.
`setting x y z gears left:basic_large down:basic_large` fills a corner gearbox, whose sides are `up`, `right`, `down` and `left` as seen
from the front. Every gear brings its shaft, and `1:shaft` or `up:shaft` adds one without a gear.

`setting x y z open front left` takes panels off a gearbox and leaves the others on. The sides are `front`, `back`, `up`, `down`, `left` and
`right`, as seen from the front. The sides that a chain goes through open by themselves. `setting x y z turn 360` sets how far
a gearshift turns, and `turn -360` makes it start the other way around.

The problem list warns about gears and chains that do not fit. The editor does not draw them.

Cogwheels, chains and the insides of gearboxes are not drawn while they move as part of an elevator or a door. They are still there.
