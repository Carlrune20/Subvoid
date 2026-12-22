# Terminals and microcontrollers

Both run the same small shell. It can reach its own files, a disk in its slot, and machines on its data wires or radio. It
cannot reach the computer that Minecraft runs on.

Click a terminal to use it. Click it with a disk to put the disk in, and sneak and click to take it out. Ctrl+C stops a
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
| Run a script when the computer starts | Save it as `/boot` |
| Put a script on a microcontroller | `cat patrol > /dev/micro0` |
| Show a greeting at start | Save it as `/motd` |
| Read a disk | `ls /disk` |

Scripts have variables, `$((1 + 2))`, `$(command)`, pipes, `>` and `>>` and `<`, `if`, `while`, `until`, `for`, `break`,
`continue`, `exit` and `read`. Commands in a pipe run one after another, so a command that never ends cannot feed the next one.

A machine without a name gets a number, in the order the computer hears of it. Name the machines that scripts use, in the block
editor. A wall switch works every machine it reaches, unless its `target` setting names one.

## Limits

| | |
| --- | --- |
| Speed | 100 steps a tick for a terminal, 40 for a microcontroller |
| Own files | 32,768 letters |
| Editor | 10,000 letters in a file |

## Disks

| Disk | Letters | Letters a tick | Damaged by |
| --- | --- | --- | --- |
| Magnetic tape | 262,144 | 32 | Nothing |
| Hard disk | 131,072 | 1,024 | Blasts and EMP |
| Solid state disk | 65,536 | 8,192 | EMP, and power cuts within 3 seconds of writing. `sync` stores everything at once |
| Hardened flash | 16,384 | 2,048 | Nothing |
