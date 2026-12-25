# Batteries and crystals

Charge is measured in mAh. Everything runs on 12 volts, so a load of 12 W takes 1,000 mAh in an hour. A machine that runs on 500 W uses
about 700 mAh a minute. Point a meter at a battery to see its charge, and what goes in or comes out.

| | Holds | Gives and takes at most |
| --- | --- | --- |
| Battery | 5,000 mAh | 1,000 W |
| Energy crystal | 20,000 mAh | 500 W |
| Lapotron crystal | 200,000 mAh | 1,000 W |

Crystals together give and take the sum of what each can. A wire still burns through when more than 2,000 W is drawn through it.

## Carrying charge

A crystal glows while it has charge. A **field case** holds four crystals of its kind, and its charge is the sum of theirs. Right click
with it in your hand to open it. Its window shows every crystal in it, and which of them are empty.

Both can be charged and used without a block for them. Click a machine that has a socket for power with a crystal, or sneak and click it
with a field case. This plugs it into the wires of that machine, where it works like any battery: it takes what generators have to
spare, and feeds what is short of power. Click again to take out the cable. It also comes out when you walk more than 6 blocks away or
put the crystal or the case down.

## Blocks for crystals

| Block | Crystals | Full |
| --- | --- | --- |
| Energy crystal accumulator | 4 energy | 80,000 mAh |
| Energy crystal array | 9 energy | 180,000 mAh |
| Lapotron crystal accumulator | 4 lapotron | 800,000 mAh |
| Lapotron crystal array | 9 lapotron | 1,800,000 mAh |

Click one with a crystal to put it in, or with an empty hand to open it. Power goes in and out on top, like that of a battery. What is in
it can be seen from the front, with a green light on a crystal with charge and a red one on an empty one. When the block is broken, the
crystals drop and keep their charge. While a block rides on an elevator or a door, its crystals cannot be seen.

In the block editor, `crystals` is how many it starts with and `charge` how full they are, in percent.

The numbers are in `Crystal.java`.
