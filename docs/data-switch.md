# Data switch and meter

A data switch joins data wires, as a junction box joins power wires. It has nine pins on each of its six sides, 54 in all, and needs no
power. Everything plugged into it is on one network, so computers, wall switches and machines find each other through it.

## Faces and pins

Each face has its number in the lower right corner.

| Face | Side |
| --- | --- |
| 1 | Front, toward whoever placed it |
| 2, 3, 4 | Right, back and left, as you walk around it to the right |
| 5, 6 | Top and bottom, seen from the front |

Pins count like the words on a page: 1 is at the upper left, 3 at the upper right and 9 at the lower right. The small lamps are green when
something is plugged in.

## From a computer

Each pin in use is a file in `/dev`: the name of the switch, the face and the pin. It appears about a second after you plug something in.

| To do this | Type |
| --- | --- |
| Send 1 to face 1, pin 9, and to nothing else | `echo 1 > /dev/data_switch0.1.9` |
| See how the machine on that pin is doing | `cat /dev/data_switch0.1.9` |
| See what is on every pin | `devices` |
| Count the pins in use | `cat /dev/data_switch0` |
| Switch off everything on face 2 | `for p in /dev/data_switch0.2.*; do echo 0 > $p; done` |

What you send goes to the machine at the other end of that wire. If that is another data switch, start with its face and pin:
`echo "2.3 1" > /dev/data_switch0.1.9`. If it is a machine with more wires behind it, those do not hear it.

A script that uses pins keeps working when you swap the lamp on a pin for another one. With names or numbers like `lamp0` it may not.
In the block editor, the `name` setting names the switch, and wires go to ports such as `1.9`.

## Finding a pin

With a data wire or a meter in your hand, a yellow cube stands in front of each pin. The one you look at turns green, and green text beside
the middle of the screen says which face and pin it is.

## The meter

Hold a meter and look at something. The green text then says:

| Look at | It says |
| --- | --- |
| A machine | What it is, its name, and how it is doing |
| A pin of a data switch | The face and the pin, what is at the other end, and what the switch last sent there |
| Any other pin | Whether it is for power, data or USB, and what is at the other end |
| A wire | What it connects, and how much it can carry |
