# Computers

Terminals, microcontrollers and [computers made of parts](hardware.md) run the same small shell. It can reach the files on its disks, and machines on its data wires or radio. It
cannot reach the computer that Minecraft runs on.

Click a terminal to use it. Click it with a disk or a part to put that in, and sneak and click to open
it up. Ctrl+C stops a
script. In `nano`, Ctrl+S saves and Ctrl+X closes.

| To do this | Type |
| --- | --- |
| List the commands | `help` |
| See every machine on the network | `ls -l /dev` |
| See how one machine is doing | `cat /dev/door0` |
| Switch a machine on or off, or open and close a door | `echo 1 > /dev/door0`, `echo 0 > /dev/door0` |
| Send an elevator to floor 2 | `echo 2 > /dev/elevator0` |
| Write a script and run it | `nano patrol`, then `sh patrol` |
| Run a script by name | Save it in `/bin` |
| Run a script when the computer starts | Save it as `/etc/startup`, or `/boot` on a microcontroller |
| Put a script on a microcontroller | `cat patrol > /dev/micro0` |
| Show a greeting at start | Save it as `/etc/motd`, or `/motd` on a microcontroller |
| See which disks there are, and how full | `df` |
| Read a disk | `ls /media`, then `ls /media/tape` |
| Give a disk a name | `label floppy0 notes` |
| Copy a folder | `cp -r /home /media/tape` |
| Erase a disk | `format floppy0` |
| Take a disk out | `eject floppy0` |
| Save what is left on a scratched disk | `recover /media/cd /home/saved` |
| Change the password or the name | `passwd`, `name gate` |
| See the parts, the power and the temperature | `parts` |

Scripts have variables, `$((1 + 2))`, `$(command)`, pipes, `>` and `>>` and `<`, `if`, `while`, `until`, `for`, `break`,
`continue`, `exit` and `read`. Commands in a pipe run one after another, so a command that never ends cannot feed the next one.

A machine without a name gets a number, in the order the computer hears of it. Name the machines that scripts use, in the block
editor. A wall switch works every machine it reaches, unless its `target` setting names one.

## Starting a computer

A computer starts from a hard disk, SSD or NVMe drive that has the system on it, which is called Lodestar. New ones have no disk.
Without a system the screen says "No bootable device". Microcontrollers need no disk and keep their files themselves.

To install the system, put in an empty hard disk and an install floppy, CD or flash drive. The creative menu has all three. The
installer asks for a drive, a name and a password. If the disk already has files, it can keep them and only replace the system.
Then type `reboot`. `install floppy0` on a computer that works makes another install disk.

| Folder | Holds |
| --- | --- |
| `/bin` | Programs. Delete one and its command is gone. Copy it back from an install disk |
| `/boot` | The system file and `settings`, which says what runs first and where you start |
| `/dev` | Drives and machines |
| `/etc` | `name`, `motd`, `startup` and the scrambled `password` |
| `/home` | Your files |
| `/media` | Every other disk, by its label |
| `/tmp` | Is emptied at every start |
| `/usr/bin` | Your own programs |
| `/var/log` | What the computer found when it started |

A computer looks at its own drives first and at install disks last. `reboot floppy0` starts from another one, which also gets you
past a forgotten password.

## Limits

| | |
| --- | --- |
| Speed | 100 steps a tick for a new terminal, 40 for a microcontroller. Other computers depend on their parts |
| Files of a microcontroller | 32,768 letters |
| Editor | 10,000 letters in a file |

## Disks

| Disk | Letters | Letters a tick | Goes in | Starts a computer | Damaged by |
| --- | --- | --- | --- | --- | --- |
| Hard disk | 131,072 | 1,024 | SATA | Yes | Blasts and EMP |
| Solid state disk | 65,536 | 8,192 | SATA | Yes | EMP, and power cuts within 3 seconds of writing. `sync` stores everything at once |
| NVMe drive | 98,304 | 32,768 | M.2, on mainboards from tier 2 | Yes | Nothing, but it makes heat |
| Floppy disk | 4,096 | 64 | Floppy drive | To install | EMP. Right-click with it to write-protect it |
| Flash drive | 32,768 | 1,024 | USB | To install | Nothing |
| CD | 49,152 | 256 | CD or Blu-ray drive | To install | Blasts scratch it. Each file is written once |
| Blu-ray disc | 196,608 | 1,024 | Blu-ray drive | To install | Blasts scratch it. Each file is written once |
| Magnetic tape | 262,144 | 32 | Tape drive | No | Nothing |

Drives go in a bay of the case. An external drive works when it touches the computer or is connected with USB cable. Click it with
a disk to put that in, and click it again to take it out.

Computers from before this change get a hard disk with the system and all their files. If they already had a hard disk or SSD, the
system goes there. Other old disks are in `/media/disk`, `/media/disk2` and so on, and scripts are changed to look there.
