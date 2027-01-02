# Microcontrollers and tablets

A microcontroller hangs on a wall and runs one script, its firmware. It needs no disk and has no screen. A new one is blank and does
nothing. What you flash onto it stays on it, also when you break it and carry it away, so you can flash a stack at your desk or take
one from a wall and read what it does. The first remark in the script shows up on the item.

| Tier | Name | Steps a tick | Firmware, bytes | Also |
| --- | --- | --- | --- | --- |
| 1 | Basic | 20 | 2,048 | Only its data wires |
| 2 | Industrial | 40 | 4,096 | Works the machines that touch it, without wires |
| 3 | Military | 60 | 8,192 | Keeps running through an EMP. Its firmware can be locked, so that nobody can read it |
| 4 | Advanced | 100 | 16,384 | Has a radio that reaches 48 blocks |

All but the basic one also have room for one card and one flash drive. Click one with an empty hand to open it or to switch it off.
Microcontrollers from before there were tiers are industrial ones now, and still have their script.

## Flashing

**With a tablet.** Click the microcontroller with the tablet in your hand. Choose a script and press Enter.

**With a programmer.** Put the programmer next to a computer, or connect the two with a USB cable. Click it with a microcontroller to
put that in, and with an empty hand to take it out.

| To do this | Type |
| --- | --- |
| Choose from a list | `flash` |
| Flash a script | `flash patrol.sh /dev/prog0` |
| Flash it and lock it, on a military one | `flash -l patrol.sh /dev/prog0` |
| Read what is on one | `cat /dev/prog0` |
| Erase it | `flash -e /dev/prog0` |
| Choose its radio channel | Put `channel 7` in the script |
| Make it a [lock](containers.md) | Put `code 4821` in the script |

Without a name, `flash` takes the first programmer with something in it. A script with a mistake in it, or one that is too long, stays
off the chip. Flashing replaces everything, and a lock goes with what it protected.

A script of up to about 200 bytes also fits through the data wires: `cat patrol.sh > /dev/micro0`. A locked one ignores that.

## The tablet

A tablet is a small computer with the same system as the others. It runs 80 steps a tick, and has a solid state disk, a battery, one
place for a radio card and one for a flash drive. `/home/blink.sh` is an example to flash.

| To do this | |
| --- | --- |
| Use it | Right-click |
| Switch it off or on | Sneak and right-click |
| Plug it into a machine | Click the machine with it |
| Put in a radio card or a flash drive | Right-click the tablet with it in your inventory. Right-click with nothing to take it out |
| Choose its radio channel | `channel 7` |

Its cable joins it to the machine's data wires, so `devices` shows everything on them. On a computer it asks for that computer's
password and shows its screen, where `log` tells what happened. The cable comes out when you walk more than 6 blocks away.

It learns where it is from the machine it is plugged into or from a wireless network, for the [map](map.md).

The battery holds 120 mAh, which lasts a little over 20 minutes of work and much longer when nobody looks at it. It charges while it is plugged into anything on a wire
with power. With a radio card it works machines from afar, through an antenna on the same channel. In a chest or on the ground it
sleeps.

## In a site

| Setting | On | Value |
| --- | --- | --- |
| `/boot` | Both | The script, with `load x y z /boot patrol.sh` |
| `locked` | Both | `true`, for a military one |
| `channel` | Advanced microcontroller | Its radio channel, unless the script chooses one |
| `chip` | Programmer | `basic`, `industrial`, `military` or `advanced` puts one in it |
