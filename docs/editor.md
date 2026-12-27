# Block editor

Start it with `./gradlew :editor:run --args="sites/test-room.site.json"`, or unpack the zip from `./gradlew :editor:distZip` and
run `bin/subvoid-editor`. Both need Java 21. On a Mac, set `JAVA_OPTS=-XstartOnFirstThread` first.

## In the window

| To do this | Use |
| --- | --- |
| Look around | Hold the right mouse button and drag. W A S D moves, Q and E go down and up, Shift goes faster |
| Move the view sideways | Hold the middle mouse button and drag |
| See the whole site | F |
| Look inside a room | `[` hides the top layer, `]` shows it again |
| Place in empty space | Page Up and Page Down move the work floor |
| Choose a tool | 1 Select, 2 Place, 3 Erase, 4 Wire, 5 Marker |
| Turn a block before or after placing it | R |
| Select an area | With Select, click one corner, then Shift-click the other. The panel on the right fills, copies or builds a room |
| Copy and paste an area | Ctrl+C, then Ctrl+V. R turns the copy and M mirrors it |
| Undo and redo | Ctrl+Z and Ctrl+Y |
| See changed textures or models | F5 |

Names, radio channels, disks and files are chosen for one machine at a time. Select it and fill in the fields on the right.
[terminals.md](terminals.md) explains names and files.

Power wires come in eight colors, which all carry 2,000 W. Choose one in the Details panel while the wire tool is active, or end
the `wire` command with `type green_wire`. Red is the usual one.

Wires follow their blocks. If something gets in the way, a wire finds another path. If there is none, it turns red and the
problem list says why. A site with errors cannot be exported. Yellow warnings are only advice.

Lamps light up in the editor when the game would light them, so a dark lamp means its power or switch is missing. The editor
follows connections but does not add up watts.

**Air and nothing are different.** Air clears whatever terrain was there. Nothing leaves the terrain as it is. Wires only run
through air.

## In the game

Export the site as an `.nbt` file into a folder called `sites` inside the Minecraft folder. Then, with cheats on:

    /subvoid place <name> [position] [none|clockwise_90|180|counterclockwise_90]

The position is the site's lowest corner. A vanilla structure block can load the same file, but without the wires.

## With commands

The same commands work in the window's command line and in scripts. `help` lists them.

    subvoid-editor sites/shack.site.json -c "new 9 6 9" -c "room 0 0 0 8 5 8 concrete" -c "picture shack.png"
    subvoid-editor sites/shack.site.json -f changes.txt

A run saves only if every command works. `editor/src/test/resources/test-room.txt` and `test-hall.txt` are full
examples. `setting` names a machine, and `load` puts a text file on a terminal. `mark loot|spawn|node|link <name> x y z` puts down a marker.
[warehouses.md](warehouses.md) explains what the markers do in buildings that the world makes.

`subvoid-editor --export <folder> <folder>` exports every site of a folder. More pairs of folders can follow.

## Site files

A `.site.json` file draws each layer as text, from the bottom up. The first line of a layer is its north edge and the first
letter is the west edge. A dot is nothing and a space is air. Keep these files in the repository. The `.nbt` is made from them.
