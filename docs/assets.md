# Assets to replace

Everything under `mod/src/main/resources/assets/subvoid/` is a stand-in: eight flat colours and plain cubes. To replace one,
save the final file under the same name. No code changes are needed.

| Block | Model files in `models/block/` | Notes |
| --- | --- | --- |
| Concrete, steel plate | `concrete.json`, `steel_plate.json` | Textures `concrete.png` and `steel_plate.png` |
| Generator, battery, lamp, switch, motor, fan | `<name>.json`, `<name>_active.json` | The second model shows while it is on. Front faces north |
| Junction box, gearbox | `junction.json`, `gearbox.json` | Front faces north |
| Shaft | `shaft.json` | 4 pixels thick, drawn upright |

| Other | File |
| --- | --- |
| Wires in the world | `textures/block/power_wire.png`, `textures/block/data_wire.png` |
| Wire spools and meter in hand | `models/item/power_wire.json`, `data_wire.json`, `meter.json` |

## Where wires attach

Models should show a socket where each wire ends. Sockets are 2x2 pixels. Positions below are for a block facing north, counted
in pixels from the west, bottom and north edges of the block.

| Block | Port | Face | Pixels |
| --- | --- | --- | --- |
| Generator, battery, motor | Power | Top | 6-7 from west, 6-7 from north |
| Motor | Data | Top | 12-13 from west, 12-13 from north |
| Lamp | Power | Bottom | 2-3 from west, 12-13 from north |
| Lamp | Data | Bottom | 12-13 from west, 12-13 from north |
| Switch | Data | Bottom | 6-7 from west, 12-13 from north |
| Junction box | Power | All six faces | 6-7 on both axes |

`catalog/blocks.json` lists every port exactly.
