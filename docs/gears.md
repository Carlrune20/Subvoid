# Gears and shifting

A motor turns a shaft at 180 rpm with 20 N·m. Gears trade one for the other: half the speed is twice the torque. Point a meter at
anything that turns to see its speed and how much of the motor's torque is in use.

## Loose gears

Click a bare shaft with a gear to put it on. Click it with an empty hand to take it off.

| Gear | Teeth | Turns with, on the shaft beside it |
| --- | --- | --- |
| Small | 8 | A large gear, which turns half as fast |
| Medium | 12 | Another medium gear, at the same speed |
| Large | 16 | A small gear, which turns twice as fast |

Two gears that mesh turn opposite ways. Their shafts have to be parallel. A small gear beside a small or medium one does not reach
it, and bigger pairs do not fit.

## Tiers

The force on a gear's teeth grows with the torque, and is higher on a small gear. Too much of it grinds the teeth off, faster the
further it is over the limit. A gear without teeth turns nothing. Two worn gears of the same kind make a better one in the crafting
grid.

| Most torque, in N·m | Small | Medium | Large |
| --- | --- | --- | --- |
| Basic | 20 | 30 | 40 |
| Industrial | 40 | 60 | 80 |
| Military | 80 | 120 | 160 |
| Advanced | 160 | 240 | 320 |

One motor cannot hurt a pair of basic gears. It can once they slow it down a second time.

## Gear case

A gear case has nine pins behind its open front. Point at a pin, which lights up, and click with a gear to put it on. Click a gear
with an empty hand to take it out.

- Each pin has room for two gears, one behind the other, and they turn together. The first goes to the back.
- Gears on neighboring pins mesh by the same rule as on shafts, if both are at the back or both in front. A gear that is too big for
  its place at the back goes in front.
- The middle pin turns the shafts at the front and at the back. The middle pin of each side turns the shaft on that side: top,
  bottom, left and right. The pins in the corners only pass turning on.
- Gears that would have to turn at two speeds at once jam everything connected to them.

For a quarter of the speed, put a small gear on the top pin and a large one in the middle, then a small one in the middle and a large
one on the bottom pin. The bottom shaft now turns four times slower than the top one.

A computer reads the speed of the middle pin and the load in percent: `cat /dev/gear_case0` answers `180 60`.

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

`setting x y z gear basic_large` puts a gear on a shaft. `setting x y z gears 5:basic_large 6:industrial_small` fills a gear case,
with the pins numbered from 1 at the top left to 9 at the bottom right as seen from the front. The problem list warns about gears
that do not exist or do not fit. The editor does not draw them.

Gears on shafts and in cases that are part of an elevator or a door are not drawn while it moves. They are still there.
