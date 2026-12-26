# Batteries

Charge is measured in mAh. Everything runs on 12 volts, so a load of 12 W takes 1,000 mAh in an hour. A machine that runs on 500 W uses
about 700 mAh a minute. Point a meter at a battery to see its charge, and what goes in or comes out.

| | Holds | Gives and takes at most |
| --- | --- | --- |
| Lithium cell | 2,000 mAh | 250 W |
| Energy crystal | 20,000 mAh | 500 W |
| Lapotron crystal | 200,000 mAh | 1,000 W |

Cells and crystals together give and take the sum of what each can. A wire still burns through when more than 2,000 W is drawn through it.

## Carrying charge

A lithium cell has a green light while it has charge and a red one when it is empty, and a crystal glows. A **field case** holds four of its
kind, and its charge is the sum of theirs. Right click with it in your hand to open it. Its window shows everything in it, and which of them
are empty.

Both can be charged and used without a block for them. Click a machine that has a socket for power with a cell or a crystal, or sneak and
click it with a field case. This plugs it into the wires of that machine, where it works like any battery: it takes what generators have to
spare, and feeds what is short of power. Click again to take out the cable. It also comes out when you walk more than 6 blocks away or put
it down.

The UX-RG9 railgun loads from lithium cells that you carry loose. A shot takes 250 mAh, so a full cell is enough for one magazine of 8. The
empty cell stays with you, and can be charged again.

## Blocks

| Block | Holds | Full |
| --- | --- | --- |
| Lithium power rig | 4 lithium | 8,000 mAh |
| Energy crystal accumulator | 4 energy | 80,000 mAh |
| Energy crystal array | 9 energy | 180,000 mAh |
| Lapotron crystal accumulator | 4 lapotron | 800,000 mAh |
| Lapotron crystal array | 9 lapotron | 1,800,000 mAh |

Click one with a cell or a crystal to put it in, or with an empty hand to open it. Power goes in and out on top. What is in it can be seen
from the front, with a green light on what has charge and a red one on an empty one. When the block is broken, what is in it drops and keeps
its charge.

In the block editor, `cells` is how many it starts with and `charge` how full they are, in percent. With `sealed` set to `true` it gives power without
losing charge, until someone opens it works a breaker on its wires or connects something new to them. The [warehouses](warehouses.md) have such batteries.

The numbers are in `PowerCell.java`. A battery from before there were cells becomes a power rig with four of them, which hold what it held.
