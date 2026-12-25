# Gears and shifting

A motor turns a shaft at 180 rpm with 20 N·m. Gears trade one for the other: half the speed is twice the torque. Point a meter at
anything that turns to see its speed and how much of the motor's torque is in use.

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

A drive chain ties two bare shafts together over a distance of up to 16 blocks, like a belt. Both turn at the same speed and the same way.

1. Click one shaft with the chain, and then the other. A blue line shows that it fits, and a red one that it does not.
2. Click either shaft with an empty hand to take the chain back.

The shafts have to be parallel and side by side, but the chain may go straight, up or at any slope. Nothing solid may be in its way. A
block that gets in later makes it snap and drop. A shaft holds one chain or one cogwheel, so put another shaft behind it to go on from
there. The chain does not carry items.

## Tiers

The force on a gear's teeth grows with the torque, and is higher on a small gear. Too much of it grinds the teeth off, faster the
further it is over the limit. A gear without teeth turns nothing. Two worn gears of the same kind make a better one in the crafting
grid.

| Most torque, in N·m | Small gear | Medium gear | Large gear | Small cogwheel | Large cogwheel |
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
| Gearshift | Reverse at half speed, neutral, half speed, same speed and double speed | Click to shift up, sneak and click to shift down | `echo 2 > /dev/gearshift0`. 0 is neutral and -1 is reverse |
| Brake | Holds its shaft against up to 100 N·m | Click | `echo 1 > /dev/brake0`, or 0 to let go |

They report the same numbers they take. A clutch that slips reports `slipping`. A switch on the same data wire works a clutch or a
brake, and moves a gearshift between neutral and first gear.

## In the block editor

`setting x y z gear basic_large_cogwheel` puts a cogwheel on a shaft.

`setting x y z chain 0 4 0` puts a chain on a shaft, to the one four blocks above it. It is enough to set one end.

`setting x y z gears 5b:basic_small 2b:basic_large 2f:basic_small 5f:basic_large` fills a nine-shaft gearbox (`gear_case`). Places are
numbered from 1 at the top left to 9 at the bottom right as seen from the front. `b` is the back and `f` the front.
`setting x y z gears left:basic_large down:basic_large` fills a corner gearbox, whose sides are `up`, `right`, `down` and `left` as seen
from the front. Every gear brings its shaft, and `1:shaft` or `up:shaft` adds one without a gear.

The problem list warns about gears and chains that do not fit. The editor does not draw them.

Cogwheels, chains and the insides of gearboxes are not drawn while they move as part of an elevator or a door. They are still there.
