# Computers made of parts

A computer is a case with parts in it. Click a case to open it, or click it with a part in hand to put the part in. It needs a
mainboard, a power supply, a CPU, DRAM and a [disk with the system](terminals.md#starting-a-computer). Everything else is a choice. A terminal has its own mainboard, power supply,
screen and network card, and comes with a basic CPU and basic DRAM. [Microcontrollers and tablets](microcontrollers.md) only take a card and a flash drive, and a [router](networks.md) only a SATA disk and a flash drive.

| Case | CPUs | DRAM | Cards | Coolers | SATA | M.2 | Bays | USB | Loses by itself |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Desktop | 1 | 2 | 2 | 1 | 2 | 1 | 1 | 2 | 40 W |
| Rack | 2 | 4 | 4 | 2 | 4 | 2 | 2 | 2 | 60 W |
| Rugged. Lets through a quarter of a blast | 1 | 2 | 4 | 1 | 2 | 1 | 1 | 1 | 50 W |

Two computers come whole, like the terminal, and take the same parts:

- The **desk computer** has a case, a screen and a keyboard for an office desk.
- The **field laptop** has a battery of 800 mAh, which lasts about 20 minutes and charges on any wire with power. Put it down and click it to use it. Sneak and click to close the lid, and it sleeps.
  When you take it down it keeps its files, its parts and its charge. Its letters are green.

The mainboard decides how many of those places work. Places without a socket are red.
The SATA disks it takes are 1, 2, 3 and 4 by tier, and the NVMe drives 0, 1, 1 and 2. A bay takes a floppy, CD, Blu-ray or tape
drive, and the disk goes next to it. A terminal has one SATA socket, one bay and one USB port.

## Tiers

Parts come in four tiers, all for the first planet. Each computes more than the one before, uses more power and makes more heat.

| Tier | Name | CPU, steps a tick | DRAM, bytes | Power supply | Cooler | Also |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | Basic | 100, 15 W | 32,768 | 120 W | 40 W | Easy to break with an EMP |
| 2 | Industrial | 140, 25 W | 49,152 | 180 W | 60 W | Takes EMP and blasts best. Heat never hurts the CPU |
| 3 | Military | 200, 45 W | 65,536 | 280 W | 75 W | Keeps running through an EMP |
| 4 | Advanced | 300, 70 W | 98,304 | 400 W | 95 W | The fastest and most fragile |

Terminals have no room for a cooler, so tiers 3 and 4 get too hot in them. Network cards are only basic, radio cards basic and
military, and control cards basic and industrial.

## What cards do

| Card | Does |
| --- | --- |
| Graphics | Draws on screens, and runs 2 [sessions](#more-than-one-monitor). Without one, screens stay dark |
| Network | Uses the data wires |
| Radio | Reaches other radios on the same channel without wires. Jammers stop it |
| Control | Works the machines that touch the case, without wires |

## Power, heat and damage

- A computer that uses more than its power supply gives switches off for 5 seconds, and then tries again.
- Every watt becomes heat. Above 80 degrees the CPU works half as fast. At 100 degrees the computer switches off, its
  CPU is damaged, and it waits until it is below 50. Add a cooler, or use less.
- Blasts and EMP damage parts. A worn part works half as well and a broken one not at all. Two damaged parts of the same kind make
  a better one in the crafting grid.
- Changing parts while it runs restarts it. Pulling out a disk or the power can lose what was just written.

## Screens and keyboards

Screens side by side join into one display of up to 8 by 6. They and the keyboard belong to the computer they touch, or to the
nearest one within 32 blocks on their data wires. The `computer` setting names another one. Click a screen or its keyboard to type.

## More than one monitor

The Bullet-Resistant Screen works the same. The two kinds do not join. [Bullets](guns.md#lights-and-screens) break screens, and a wrench repairs them.

Screens that do not touch are separate monitors, and each shows a session of its own: tty1, tty2 and so on. A session has its own
login, folder and programs, and all of them share the CPU, the memory and the disks. Each graphics card runs 2 sessions, so a rack
with three has 6. A new monitor gets the first session that no other one shows. When all are taken, it shows tty1.

Type `tty 2` or just `tty2` to show another session on the monitor you type on, and `tty` to list them. Two monitors with the same
session show exactly the same, in letters that fit the larger one. The computer remembers which monitor shows what.

- `/etc/startup` runs on tty1, which the largest monitor gets when they are all new.
- One keyboard is enough to click and type on every monitor. A click on a keyboard types on the monitor closest to it.
- A session goes on when no monitor shows it, until the computer restarts.

## In the block editor

| Setting | Example |
| --- | --- |
| `parts` | `basic_board basic_supply basic_processor basic_memory basic_graphics basic_network` |
| `disk` | `hdd`, or several, such as `nvme floppy cd`. `floppy:install` is an install disk, and `cd:radar` has [software](terminals.md#software) on it. The first hard disk, SSD or NVMe gets the system |
| `software` | `map radar` installs both before anyone comes |
| `system` | `none` leaves the disks as they are |
| `scratches` | How many of 100 places on its floppies, CDs and Blu-ray discs are scratched |
| `label` | The label of the disk in an external drive |
| `phosphor` | `white`, `green` or `cyan`, unless someone picks another with the `color` command |
| `letters` | `3` makes the letters on its screens three times as large, for signs that people read from far away. 1 to 9 |
| `channel` | The radio channel, 1 to 16 |
