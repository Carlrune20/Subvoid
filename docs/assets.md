# Assets to replace

Textures are in `mod/src/main/resources/assets/subvoid/textures/`. To replace one, save the new file under the same name. It must be
square, and 16, 32, 64, 128 or 256 pixels wide. No code changes are needed. The game and the block editor use the same files.

The block textures are 32 pixels wide, cut from the pictures CJizzy supplied. The models are built after the same pictures and share
textures: `steel_plate.png`, `machine.png`, `metal.png` and `casing.png` are on most machines, so replacing one changes them all.
Each model lists the textures it uses, and opens in [Blockbench](https://www.blockbench.net) as a "Java Block/Item" model.

- Parts that glow have two textures, such as `lens.png` and `lens_off.png`, or are a small box with its own light in the model.
- Items carried in hand are flat pictures, `item/<name>.png`, 16 pixels wide.

Still from before: the items in hand and the three wires in the world, which were not in the pictures.

| Block | Model files in `models/block/` | Notes |
| --- | --- | --- |
| Concrete, steel plate | `concrete.json`, `steel_plate.json` | Textures `concrete.png` and `steel_plate.png` |
| Generator, battery, breaker, lamp, switch, motor, fan, jammer, door drive | `<name>.json`, `<name>_active.json` | The second model shows while it is on. Front faces north |
| Junction box, gearbox, corner gearbox, EMP charge, rope pulley | `<name>.json` | Front faces north |
| Terminal | `terminal.json` | The game writes on the front, on the glass, 11.6 pixels wide, starting 2.2 pixels from the side and from the top. `MachineRenderer` holds these numbers |
| Ceiling light, emergency light, sensor, antenna, microcontroller, elevator call panel | `<name>.json`, `<name>_active.json` | Drawn hanging on a wall behind them, facing north. The game tips them onto floors and ceilings |
| Fan rotor | `fan_rotor.json` | Drawn separately inside the fan's housing, because it turns about the middle of the block. `fan_item.json` is the fan with its rotor, for the hand |
| Platform | `platform.json` | A grate on a braced frame, for elevator floors and catwalks |
| Covered shaft | `covered_shaft.json` | Drawn upright |
| Door panel | `door_panel.json` | A thin wall that runs from west to east, for sliding doors. Doors can be made of any other block too |
| Shaft | `shaft.json` | 4 pixels thick, drawn upright |

| Other | File |
| --- | --- |
| Wires in the world | `textures/block/power_wire.png`, `textures/block/thin_power_wire.png`, `textures/block/data_wire.png` |
| Wire spools and meter in hand | `models/item/power_wire.json`, `thin_power_wire.json`, `data_wire.json`, `meter.json` |
| Welding tool in hand | `models/item/welder.json` |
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
