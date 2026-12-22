# Assets to replace

Everything under `mod/src/main/resources/assets/subvoid/` is a stand-in: ten flat colours and plain cubes. To replace one,
save the final file under the same name. No code changes are needed.

| Block | Model files in `models/block/` | Notes |
| --- | --- | --- |
| Concrete, steel plate | `concrete.json`, `steel_plate.json` | Textures `concrete.png` and `steel_plate.png` |
| Generator, battery, breaker, lamp, switch, motor, fan, jammer, door drive | `<name>.json`, `<name>_active.json` | The second model shows while it is on. Front faces north |
| Junction box, gearbox, corner gearbox, EMP charge, rope pulley | `<name>.json` | Front faces north |
| Terminal | `terminal.json` | The game writes on the front, 14 pixels wide and 9 high, starting 1 pixel from the side and 2 from the top |
| Ceiling light, emergency light, sensor, antenna, microcontroller, elevator call panel | `<name>.json`, `<name>_active.json` | Drawn hanging on a wall behind them, facing north. The game tips them onto floors and ceilings |
| Fan rotor | `fan_rotor.json` | Drawn separately in front of the fan, because it turns about the middle of the block |
| Covered shaft | `covered_shaft.json` | A full block, drawn upright |
| Door panel | `door_panel.json` | One block of a door that runs from west to east. These are small doors, up to 3 by 3 panels. Big doors are made of ordinary blocks and need no model |
| Shaft | `shaft.json` | 4 pixels thick, drawn upright |

| Other | File |
| --- | --- |
| Wires in the world | `textures/block/power_wire.png`, `textures/block/thin_power_wire.png`, `textures/block/data_wire.png` |
| Wire spools and meter in hand | `models/item/power_wire.json`, `thin_power_wire.json`, `data_wire.json`, `meter.json` |
| Glue in hand | `models/item/glue.json` |
| Fuel can and disks | `models/item/fuel_can.json`, `tape_disk.json`, `hdd_disk.json`, `ssd_disk.json`, `flash_disk.json` |

## Where wires attach

Models should show a socket where each wire ends. Sockets are 2x2 pixels. Positions below are for a block facing north, counted
in pixels from the west, bottom and north edges of the block.

| Block | Port | Face | Pixels |
| --- | --- | --- | --- |
| Generator, battery, motor, jammer | Power | Top | 6-7 from west, 6-7 from north |
| Generator, motor, jammer, EMP charge | Data | Top | 12-13 from west, 12-13 from north |
| Lamp | Power | Bottom | 2-3 from west, 12-13 from north |
| Lamp | Data | Bottom | 12-13 from west, 12-13 from north |
| Switch | Data | Bottom | 6-7 from west, 12-13 from north |
| Terminal | Power | West | 12-13 from north, 0-1 from bottom |
| Terminal | Data | East | 12-13 from north, 0-1 from bottom |
| Door drive | Power, data | Front | 2-3 and 12-13 from west, 12-13 from bottom |
| Junction box | Power | All six faces | 6-7 on both axes |

`catalog/blocks.json` lists every port exactly.
