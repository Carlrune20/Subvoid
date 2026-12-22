# Computers made of parts

A computer is a case with parts in it. Click a case to open it, or click it with a part in hand to put the part in. It needs a
mainboard, a power supply, a processor and memory. Everything else is a choice. A terminal has its own mainboard, power supply,
screen and network card, and comes with an office processor and memory. A microcontroller only takes one card and one disk.

| Case | Processors | Memory | Cards | Coolers | Disks | Loses by itself |
| --- | --- | --- | --- | --- | --- | --- |
| Desktop | 1 | 2 | 2 | 1 | 1 | 40 W |
| Rack | 2 | 4 | 4 | 2 | 4 | 60 W |
| Rugged. Lets through a quarter of a blast | 1 | 2 | 4 | 1 | 2 | 50 W |

The mainboard decides how many of those places work. Places without a socket are red.

## Where parts come from

There are no tiers. Parts are good at what they were made for.

| Origin | Character |
| --- | --- |
| Office | Common and frugal, and easy to break with an EMP |
| Industrial | Slow and tough. The power supply lasts 3 seconds without power, and heat never hurts the processor |
| Military | Strong and shielded, and uses a lot of power |
| Laboratory | The fastest, hot and fragile |

## What cards do

| Card | Does |
| --- | --- |
| Graphics | Draws on screens. Without one, screens stay dark |
| Network | Uses the data wires |
| Radio | Reaches other radios on the same channel without wires. Jammers stop it |
| Control | Works the machines that touch the case, without wires |

## Power, heat and damage

- A computer that uses more than its power supply gives switches off for 5 seconds, and then tries again.
- Every watt becomes heat. Above 80 degrees the processor works half as fast. At 100 degrees the computer switches off, its
  processor is damaged, and it waits until it is below 50. Add a cooler, or use less.
- Blasts and EMP damage parts. A worn part works half as well and a broken one not at all. Two damaged parts of the same kind make
  a better one in the crafting grid.
- Changing parts while it runs restarts it. Pulling out a disk or the power can lose what was just written.

## Screens and keyboards

Screens side by side join into one display of up to 8 by 6. They and the keyboard belong to the computer they touch, or to the
nearest one within 32 blocks on their data wires. The `computer` setting names another one. Click a screen or its keyboard to type.

## In the block editor

| Setting | Example |
| --- | --- |
| `parts` | `office_board office_supply office_processor office_memory office_graphics office_network` |
| `disk` | `hdd`, or several, such as `ssd flash` |
| `phosphor` | `white`, `green` or `cyan` |
| `channel` | The radio channel, 1 to 16 |
