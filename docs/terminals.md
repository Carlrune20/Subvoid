# Computers

Terminals, [tablets, microcontrollers](microcontrollers.md) and [computers made of parts](hardware.md) run the same small shell. It can reach the files on its disks, and machines on its data wires or radio. It
cannot reach the computer that Minecraft runs on.

Click a terminal to use it. Click it with a disk or a part to put that in, and sneak and click to open
it up. Ctrl+C stops a script or program. Tab finishes names, and the up arrow brings back earlier commands. Escape
only takes you away from the screen, so a program such as the dashboard keeps running.

| To do this | Type |
| --- | --- |
| List the commands | `help` |
| See every machine on the network | `devices`, or `dash` for live gauges |
| Look through folders and move files | `files` |
| See what runs, and stop it | `top`, or `ps` and `kill 3` |
| Use another computer from here | `ssh gate` |
| See how one machine is doing | `cat /dev/door0` |
| Switch a machine on or off | `echo 1 > /dev/fan0`, `echo 0 > /dev/fan0` |
| Send to one pin of a [data switch](data-switch.md) | `echo 1 > /dev/data_switch0.1.9` |
| Change the color and brightness of a [light](lights.md) | `echo amber 40% > /dev/lamp0` |
| Open and close a door, by its gearshift | `echo 1 > /dev/gearshift0`, `echo 0 > /dev/gearshift0` |
| Send an elevator to floor 2 | `echo 2 > /dev/elevator0` |
| Write a script and run it | `nano patrol`, then `sh patrol` |
| Run a script by name | Save it in `/usr/bin` |
| Run a script when the computer starts | Save it as `/etc/startup`, or `/boot` on a microcontroller |
| Put a script on a [microcontroller](microcontrollers.md) | `flash patrol.sh /dev/prog0` |
| Choose the color of the screen | `color green`. `color` lists them, and `color off` goes back |
| Show another session on this monitor | `tty 2`, or `tty2`. `tty` lists them. Computers with a screen of their own have 2, others 2 for each [graphics card](hardware.md#more-than-one-monitor) |
| Write in a color | `color red "Reactor is hot"` |
| Choose the radio channel | `channel 7` |
| Show a greeting at start | Save it as `/etc/motd`, or `/motd` on a microcontroller |
| See which disks there are, and how full | `df` |
| Read a disk | `ls /media`, then `ls /media/tape` |
| Give a disk a name | `label floppy0 notes` |
| Copy a folder | `cp -r /home /media/tape` |
| Erase a disk | `format floppy0` |
| Take a disk out | `eject floppy0` |
| Look for damaged files, and repair programs | `fsck`, or `fsck -f` with an install disk in a drive |
| See what happened | `log` |
| Install software from a disk | `pkg search`, then `pkg install radar` |
| Save what is left on a scratched disk | `recover /media/cd /home/saved` |
| Change the password or the name | `passwd`, `name gate` |
| See the parts, the power and the temperature | `parts` |

The prompt says who you are, on which computer and in which folder, as in `anna@gate:~/plans$`. `~` is your own folder. A computer
without a name is `localhost`.

## Scripts

| | |
| --- | --- |
| Variables | `x=5`, `x+=6`, `$x`, `${x:-5}` if it may be empty, `${#x}` for its length |
| Cutting | `${x%.*}` and `${x#*.}` cut off an end, `${x/a/b}` replaces, `${x:2:3}` takes a part, `${x^^}` makes capitals |
| Lists | `doors=(gate hatch)`, `doors+=(vent)`, `${doors[0]}`, `"${doors[@]}"` for all, `${#doors[@]}` for how many |
| Sums | `$((x * 2 + 1))` |
| Choices | `if`, `elif`, `else`, `fi`, and `case $x in door*) ... ;; esac` |
| Loops | `while`, `until`, `for`, `break`, `continue` |
| Functions | `shut() { echo 0 > /dev/$1; }`, then `shut gate`. `local` keeps a variable inside, and `return` leaves |
| Input and output | `read`, `$(command)`, pipes, `>`, `>>` and `<` |
| Known names | `$1`, `$@`, `$#`, `$?`, `$RANDOM`, `$SECONDS`, `$USER`, `$HOSTNAME`, `$HOME`, `$PWD`, `$COLUMNS`, `$LINES` |

Commands in a pipe run one after another, so a command that never ends cannot feed the next one. `alias ll='ls -l'` gives a command
a short name. `/etc/profile` runs each time someone logs in, which is the place for aliases and functions that should stay.

An `&` behind a command runs it in the background. `jobs` lists those, `fg` brings one to the front, `wait` waits for them and `kill 2`
stops one. Everything that runs shares the steps of the computer, so a busy one gets slower. At most 16 things run at once.

The editor shows line numbers. Ctrl+S saves and says so if the script has a mistake. Ctrl+X closes, Ctrl+F finds, Ctrl+G goes to a line,
Ctrl+Z and Ctrl+Y undo and redo, Ctrl+K cuts a line and Ctrl+U puts it back.

A machine without a name gets a number, in the order the computer hears of it. Name the machines that scripts use, in the block
editor. A wall switch works every machine it reaches, unless its `target` setting names one.

## Colors

The colors are white, gray, red, orange, yellow, green, cyan, blue and purple. `color green` changes the whole screen and stays after a
restart. Only an administrator can do that. With text behind it, `color` only prints that text in the color. Put it in `$( )` to color a
part of a line, and put quotes around variables, because an empty one without quotes changes the whole screen instead:

```
if [ "$heat" -gt 80 ]; then state=$(color red HOT); else state=$(color green OK); fi
echo "Reactor: $state"
```

Colors also last in files, so `color orange "Keep out" > /etc/motd` makes a colored greeting. The editor shows a `¤` where a color
starts and ends. Programs that take the whole screen, such as `dash`, use one color.

## Services and the log

A script in `/etc/service` starts with the computer and runs in the background, even while nobody is logged in. What it says goes to the
log. `service` lists them, `service stop beacon` stops one, and `service disable beacon` keeps it from starting by itself.

`log` shows the last 100 things that happened: starts, power cuts, logins, wrong passwords and what services said. `log text` adds a line.

## The dashboard

`dash` shows every machine, and Enter switches one on or off. To choose machines, write `/etc/dashboard` with one on each line: the
machine, a title, the lowest and highest value, and a unit.

```
reactor_fan | Reactor fan | 0 | 360 | rpm
gate | Main gate
```

Put `dash` in `/etc/startup` of a computer with a display wall to have it there all the time.

## People

`passwd` sets the password of the computer. `user add anna` adds someone with their own folder in `/home`, and from then on the computer
asks for a name. Guests can only change files in their own folder, in `/tmp` and on other disks, and they cannot switch machines.
`user add anna admin` lets someone change everything. `logout` is for the next one.

In a site, the setting `password` gives a computer a password for its owner.

## Other computers

Computers on the same data wires, or on the same radio channel, can reach each other by name. [Networks](networks.md) explains how to reach further, with
routers, access points and dishes, and how to send mail.

| To do this | Type |
| --- | --- |
| Find them | `ping` |
| Listen to orders that pass by on the same wires | `tap` |
| Use one as if you sat there | `ssh gate`, or `ssh anna@gate`. `exit` comes back |
| Run one command there | `ssh gate cat /dev/door0` |
| Copy a file there, or from there | `scp notes gate:/home`, `scp gate:/home/notes .` |

It asks for the password of the other computer if that has one. Names in its `/etc/trusted`, one on each line, get in without. Anyone can
call their computer by a trusted name, so choose with care. `remote=off` in `/boot/settings` keeps everyone out.

The network carries one small frame a tick for each connection, so a screen takes about a second and a long file some seconds more.
Microcontrollers only answer `ping`.

## Software

`pkg search` lists what is on the disks in the drives, `pkg install` and `pkg remove` do what they say, and `pkg` shows what is installed. The
creative menu has these.

| Disk | What it does |
| --- | --- |
| `lift`, a CD | Shows every elevator and sends them to a floor |
| `radar`, a CD | Watches every sensor, and remembers who was seen last |
| `watchman`, a floppy | A service that logs every door that opens and every sensor that sees someone |
| `safe`, a floppy | A game |
| `map`, a flash drive | A [map](map.md) of the land with its areas and sites |

`pkg make beacon /media/floppy beacon.sh` puts your own script on a disk for others. In a site, `cd:radar` in the `disk` setting is a CD with
the radar on it.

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
| `/etc` | `name`, `motd`, `startup`, `profile`, `dashboard`, `color`, `trusted`, the folder `service`, and the scrambled `password` and `users` |
| `/home` | Your files. `.history` holds what you typed |
| `/media` | Every other disk, by its label |
| `/tmp` | Is emptied at every start |
| `/usr/bin` | Your own programs, and installed ones |
| `/usr/pkg` | Which files belong to installed software |
| `/var/log` | `system` is the log, and `boot` is what the computer found when it started |

A computer looks at its own drives first and at install disks last. `reboot floppy0` starts from another one, which also gets you
past a forgotten password.

## Limits

| | |
| --- | --- |
| Speed | 100 steps a tick for a new terminal, 80 for a tablet, 20 to 100 for a microcontroller. Other computers depend on their parts |
| Files of a microcontroller | 2,048 to 16,384 bytes |
| Editor | 10,000 bytes in a file |

## Disks

Every letter in a file takes one byte. In the creative menu all disks are together at the end of the Subvoid tab.

| Disk | Bytes | Bytes a tick | Goes in | Starts a computer | Damaged by |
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

Computers with an older version of the system get the new programs at their next start, also when they were installed from an older install
disk. What someone deleted stays deleted.
