# Containers and locks

Crates, cases, lockers and safes, after CJizzy's concept art. They are with the building blocks in the creative menu.

| Container | Holds | Lock |
| --- | --- | --- |
| Storage crate, olive cargo crate, rusty cargo crate | 27 stacks | None |
| Ammo case, medical case | 18 stacks | None |
| Bolted locker | 27 stacks | Bolts, with a wrench |
| Cage locker | 27 stacks. Everyone sees six of the things in it | Electronic |
| Weapon rack | 5 weapons, which everyone sees. Click a place with a gun to put it there, and with an empty hand to take it | Electronic |
| Laboratory fridge | 18 stacks. With 60 W it is lit. Its vials show how full it is | Electronic |
| Armory safe | 27 stacks | Electronic. A new one has it already |

Whatever stacks to 64 in Minecraft stacks to 128 here, blocks and items of the game included. What has a smaller limit keeps it.

What is in a container drops when it breaks. A locked one stays shut: nobody can dig it up or take it off with a wrench, and no hopper or pipe gets in or out.
A strong blast still breaks it, and what was inside falls out. The safe holds against more than the others.

## The bolted locker

Click it with a wrench to bolt it shut. That needs no power. A crowbar bends the bolts in about three seconds, and a welding tool cuts them in four. Both make noise.

## The electronic lock

One lock fits the cage, the rack, the fridge and the safe: a [microcontroller](microcontrollers.md) of any kind.

1. Click the container with a microcontroller.
2. Give it power. The lock takes 5 W. Click the container with a wrench to choose the side that its power and data wires go to.
3. Sneak and click it with an empty hand to choose a code of 4 to 8 numbers.

From then on it locks itself two seconds after someone closes it, and a rack ten seconds after someone used it. A click shows the keys. After a wrong code
the lock waits three seconds, for the network too, so trying every code takes hours.

| Light | |
| --- | --- |
| Amber | Locked |
| Green | Open |
| Dark | No power. It stays as it was, and its keys do nothing |

The code is a line in the script on the microcontroller, `code 4821`. You can also flash it with that line before you put it in, and other lines stay on it.

## The door lock

A door lock holds nothing. It goes in the wall beside a container door, and touches any part of it. While it is locked, the door does not open or break. The
right code opens the door and leaves you five seconds before the lock is ready again. The ways in below work on it like on any other lock.

## From the network

With a data wire, a computer sees the lock as a device, which says 1 while it is open and 0 while it is locked. A lock without power says nothing.

| To do this | Type |
| --- | --- |
| Open it, until someone locks it | `echo 4821 > /dev/armory_safe0` |
| Lock it | `echo 0 > /dev/armory_safe0` |

Wall switches talk to every machine at once, and a lock ignores that. Who may open what and when is up to your scripts.

## Ways in without the code

| Way | What it takes | What stops it |
| --- | --- | --- |
| Look for it | People write codes into scripts and notes. Read their computers | Passwords |
| Listen | Connect a computer or a tablet to the same data wire and type `tap`. It shows every order that passes by, so wait until someone opens the lock from the network | A [data switch](data-switch.md), which keeps its other pins out of it, or the keys instead of the network |
| Read the chip | A crowbar tears the lock off in about three seconds. Put its microcontroller into a programmer and type `cat /dev/prog0` | A military one that was flashed with `flash -l` |
| Bring your own lock | The container stays shut without one. Fit a microcontroller that you flashed with a code of your own, and enter that | Time: it needs a programmer or a tablet, a microcontroller and power |
| A pulse | An EMP charge makes the lock let go | A military microcontroller |
| Cut it open | Hold the welding tool on it: 5 seconds for a fridge, 10 for a cage or a rack, 30 for a safe. It works without power | Someone who hears it |

A crowbar in your hand does nothing to an open lock unless you sneak.

A computer on the same wires hears an order if it is connected straight to a port that the order passes. `tap 5` ends after five orders, and Ctrl+C ends it at
once. It is new in Lodestar 6. Older computers get it when they start.

## In a site

| Setting | On | Value |
| --- | --- | --- |
| `code` | All with an electronic lock | The code. The container starts locked, with an industrial microcontroller unless `chip` says otherwise |
| `chip` | The same | `basic`, `industrial`, `military` or `advanced` |
| `locked` | The same | `true` keeps others from reading a military chip |
| `locked` | Bolted locker | `true` bolts it shut |
| `name` | All with an electronic lock | Its name on the network |

All of them can start with random loot, like Minecraft's chests: `LootTable` in their block data.

The code is `Locker.java`, `LockedBlock.java` and `LockMenu.java`, with `KeyLock.java` for the code itself, and `StorageCrate.java` for the crates and cases.
Pictures: `./gradlew :mod:runShowcase -Pviews=containers -Pshots=/tmp/shots`.
