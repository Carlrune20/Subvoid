# Models and textures

Models are in `mod/src/main/resources/assets/subvoid/models/`, textures in `textures/` next to it. The game and the block editor use
the same files. They follow CJizzy's concept art: light grey shells, dark frames, blue, cyan, green and amber accents, and 32 pixels
to a block.

All blocks share a few materials, so that they fit next to each other. Each has seven tones from dark to light, with bluish shadows and
warm lights, and its own grain, worn edges and scratches:

| Material | Where |
| --- | --- |
| Painted shell, light grey | Power, computers, lights and small devices |
| Cast steel, mid grey | Everything that turns or moves: shafts, gearboxes, clutch, brake, gearshift, fan, bearing, pulley, door drive, door panel, platform, pipe |
| Dark frame, bare metal | Frames, vents and feet, and shafts, sockets and bolts on both kinds |
| Blue, red, copper, olive, amber | Small parts only, in quiet tones. Bright colors are for things that glow |

Ground blocks keep Minecraft's 16 pixels, because they stand next to its plants. Their tones are close together and have no large light
or dark areas, which would show as a grid on a hillside.

Every block and item has one texture sheet with its own name, which holds all its sides, and a model that says where each side is on
the sheet. The states of a block share its sheet. To repaint something, change the sheet and keep its size. To change its shape, open
the model in [Blockbench](https://www.blockbench.net) as a "Java Block/Item" model.

Lights, screens and other parts that glow are boxes of their own in the model, with their own light. The glass of [lights](lights.md) is painted in greys, and gets its color in the game.

The first, rusty set is in `art/worn/`. It is for run-down places later, and is not part of the mod yet.

| Block | Model files in `models/block/` | Notes |
| --- | --- | --- |
| Office furniture, field laptop, desk computer | `office_*.json`, `desk_*.json`, `filing_cabinet.json`, `laptop*.json` | After the sheets for offices and the laptop. Partition, whiteboard, printer, water cooler, plant and coffee machine are plain, because there is no art for them yet |
| Crates, cases | `*_cargo_crate.json`, `ammo_case.json`, `medical_case.json` | The sign for medicine is ours, because the red cross belongs to someone |
| Lockers, rack, fridge, safe | `bolted_locker*.json`, `cage_locker*.json`, `weapon_rack*.json`, `lab_fridge*.json`, `armory_safe*.json` | Made of parts: the box, the bolts or the open door, and the lock. `electronic_lock_*.json` is the lock of the cage and the fridge, in dark, amber and green |
| Concrete, steel plate | `concrete.json`, `steel_plate.json` | The same picture on every side, which repeats without a seam |
| Generator, breaker, lamp, switch, motor, fan, jammer, door drive, clutch, brake, computer cases, programmer | `<name>.json`, `<name>_active.json` | The second model shows while it is on. Front faces north |
| Lithium power rig, energy and lapotron crystal accumulators and arrays | `lithium_power_rig.json`, `<kind>_crystal_accumulator.json`, `<kind>_crystal_array.json` | One model with every cell and every light of the gauge in it. The tint index of a face says what it belongs to: 10 plus twice the place for an empty cell, 11 plus twice the place for a charged one, 40 and up for the gauge. `CellModel` leaves out what is not there |
| Dynamo | `dynamo.json`, `dynamo_active.json` | After the generator in the concept art of 26 December. Front faces north, and the shaft goes through to the back |
| Fuel assembly | `fuel_assembly_0.json` to `_4.json`, and `_active` | One for each number of rods. The rods shine blue while they react |
| Control rod, its frame and drive | `control_rod.json`, `rod_frame.json`, `rod_drive.json` | The rods after those on the reactor in the same picture. The drive is the elevator pulley with a magnet on top |
| Vessel inlet and outlet, steam generator, hot water pipe | `vessel_inlet.json`, `vessel_outlet.json`, `steam_generator.json`, `hot_water_pipe_*.json` | After the vessel and the pipes there |
| Steam turbine | `steam_turbine.json`, `steam_turbine_rotor.json` | After the turbines there. The rotor turns, and is centered in its block |
| Condenser, pump, tank, geothermal tap | `condenser.json`, `water_pump.json`, `water_tank_0.json` to `_4.json`, `geothermal_tap.json` | After the machines around them there |
| Pipes, valves and vent | `water_pipe_*.json`, `steam_pipe_*.json`, `water_valve.json`, `steam_valve.json`, `steam_vent.json` | Gray with orange bands for steam and blue ones for water |
| Solar array | `solar_array.json`, `solar_neck.json`, `solar_frame.json`, `solar_panel.json` | After the solar field in the concept art of 26 December. Only the foot is in the block. The neck turns, the frame leans on it, and there is one panel for each that is on it, made lying flat |
| Sun sensor | `sun_sensor.json`, `sun_sensor_active.json` | From the same picture |
| Wind turbine | `wind_turbine.json`, `wind_hub.json`, `wind_blade.json` | From the same picture, and front faces north. The hub and three blades are drawn separately, because they turn. The blade has its foot at the lowest place a model can reach |
| Upright wind turbine | `upright_wind_turbine.json`, `upright_mast.json`, `upright_blade.json` | From the same picture. The mast and the blades are drawn two blocks higher |
| Wind gauge | `wind_gauge.json`, `wind_gauge_cups.json` | The cups turn |
| Tower shaft | `lattice_truss.json`, `tower_shaft_item.json` | The lattice with the bare shaft in it |
| Junction box, gearbox, corner gearbox, gear case, EMP charge, rope pulley, elevator pulley, keyboard | `<name>.json` | Front faces north |
| Router, dish | `<name>.json`, `<name>_active.json` | Plain test models until there is concept art. The ports of the router and of the dish are at the back, near the floor |
| Access point | `access_point.json`, `access_point_active.json` | A plain test model, drawn hanging on a wall behind it, facing north |
| Terminal | `terminal.json`, `terminal_active.json` | The game writes on the glass, which is tilted. `MachineRenderer` holds the numbers. `terminal_item.json` is for the hand |
| Screen | `screen.json`, `screen_active.json` | The glass and the back. `screen_left.json`, `_right`, `_up` and `_down` are the edges, which are left out where another screen of the same display is |
| Bullet-Resistant Screen | `armored_screen.json` and so on | The models of the screen with a sheet of its own |
| Cracked and broken glass | `<light>_cracked.json`, `<light>_cracked_active.json`, `<light>_broken.json`, `screen_cracks.json`, `screen_broken.json`, and the same for the terminal | Lights use their own models with another sheet. Screens get a pane in front of the letters. All are painted over the whole ones by a script, so change those first |
| Ceiling light, emergency light, sensor, antenna, the four microcontrollers, elevator call panel | `<name>.json`, `<name>_active.json` | Drawn hanging on a wall behind them, facing north. The game tips them onto floors and ceilings |
| The twelve lights from the concept art of 25 December | `<name>.json`, `<name>_active.json` | Drawn on a wall behind them, facing north, except for the work lantern, which stands. The floodlight shines down there, and sideways when it is on a floor. `rotating_hazard_beacon_mirror.json` is drawn separately, because it turns |
| Fan rotor | `fan_rotor.json` | Drawn separately inside the fan's housing, because it turns about the middle of the block. `fan_item.json` is the fan with its rotor, for the hand |
| Bearing | `bearing.json`, `bearing_plate.json` | A plain test model. The plate is drawn separately, because it turns with the load about the middle of the block. Both are drawn on a wall behind them, with the plate facing north. `bearing_item.json` is both, for the hand |
| Valve wheel, hand winch | `valve_wheel.json` and `valve_wheel_wheel.json`, `hand_winch.json` and `hand_winch_crank.json` | Plain test models. The second one is drawn separately, because it turns about the middle of the block. Both hang on a wall behind them, facing north. `<name>_item.json` is both, for the hand |
| Drive chain | `chain_link.json` | A plain test model of one link, along x through the middle. The game lays out one every 0.2 blocks, or smaller ones closer together if an end is in a gearbox |
| Pipe | `pipe.json` | A plain test model, drawn upright |
| Platform | `platform.json` | A grate on a braced frame, for elevator floors and catwalks |
| Gearshift | `gearshift_f.json`, `gearshift_r.json`, `gearshift_n.json` | Forward, reverse, and waiting between two turns |
| Gears and cogwheels | `models/obj/gear_small.obj`, `gear_medium.obj`, `gear_large.obj`, `cogwheel_small.obj`, `cogwheel_large.obj`, and `textures/item/basic_gear.png` to `advanced_gear.png` | Turning about z through the middle. One block wide between the shafts of two gears, which gearboxes draw at about a quarter of that. Cogwheels are drawn as they are: a small one reaches 0.5 blocks to where it meshes and a large one 0.91 |
| Shafts inside gearboxes | `thin_shaft.json` | Along z, and drawn as long as they need to be |
| Covered shaft, shaft | `covered_shaft.json`, `shaft.json` | Drawn upright |
| Door panel | `door_panel.json` | A thin wall that runs from west to east, for sliding doors. Doors can be made of any other block too |

Items carried in hand are models too, in `models/item/`. Computer parts are `<tier>_<part>.json`. Basic parts are light grey and
green, industrial ones dark with orange, military ones olive, and advanced ones white and blue. Wires in the world are plain colors
in `textures/block/`, one for data and eight for power.

Backpacks are `patrol_pack.json`, `recon_pack.json`, `assault_pack.json` and `heavy_rucksack.json`, after the concept art of 26 December, with
hard shells, clamps and green lights. The same model is on the back of whoever wears it: its outer side faces north, the shoulders are 13 pixels
up, and the back is 10 pixels from the north side. `BackpackLayer` holds these numbers.

Lithium cells and crystals are `<name>.json` when empty and `<name>_charged.json` with charge. Field cases, `<name>_case.json`, have all
four in the model, marked with tint indexes like in the blocks for them.

The tablet is `tablet.json` with a dark screen and `tablet_on.json` with a lit one.

## Weapons and armor

They follow CJizzy's concept art too. They can be carried and worn, but do nothing yet.

Guns point north and share one style: hulls with cut corners, slanted vents, dark grips. Parts that will glow later are boxes of their
own, named `glow` in the model. Melee weapons stand upright with the edge to the north.

Each set of armor has one texture, `textures/item/<set>_armor.png`, for the items and for the people who wear it. The items are
`models/item/<set>_helmet.json`, `_chest`, `_legs` and `_boots`. The worn shapes are in `armor/<set>.json`, as boxes on the parts of
Minecraft's player model: `at` is the corner of a box, `size` its size, `grow` how much it is widened on each side without changing its
place on the texture, and `uv` that place. The texture has two pixels for each of these units.

## Where wires attach

Models should show a socket where each wire ends. Sockets are 2x2 pixels. Positions below are for a block facing north, counted
in pixels from the west, bottom and north edges of the block.

| Block | Port | Face | Pixels |
| --- | --- | --- | --- |
| Generator, lithium power rig, blocks for crystals, motor, jammer | Power | Top | 6-7 from west, 6-7 from north |
| Generator, motor, jammer, EMP charge | Data | Top | 12-13 from west, 12-13 from north |
| Lamp | Power | Bottom | 2-3 from west, 12-13 from north |
| Lamp | Data | Bottom | 12-13 from west, 12-13 from north |
| Switch | Data | Bottom | 6-7 from west, 12-13 from north |
| Terminal | Power | West | 12-13 from north, 0-1 from bottom |
| Terminal | Data | East | 12-13 from north, 0-1 from bottom |
| Desktop, rack and rugged computer | Power | West | 12-13 from north, 0-1 from bottom |
| Desktop, rack and rugged computer | Data | East | 12-13 from north, 0-1 from bottom |
| Screen | Data | Bottom | 6-7 from west, 14-15 from north |
| Door drive | Data | Front | 12-13 from west, 12-13 from bottom |
| Junction box | Power | All six faces | 6-7 on both axes |
| Data switch | Data | All six faces | A grid of nine, at 2-3, 6-7 and 10-11 from the left and the top of the face as you look at it |

`catalog/blocks.json` lists every port exactly.

## Interface

The inventory, the hotbar and the corners of the screen are on one sheet, after CJizzy's concept art. It exists four times,
`textures/gui/tactical_2.png` to `tactical_6.png`: the number says how many pixels of the screen one pixel of the interface has. The game
takes the one that fits the interface size of the player, so that everything is sharp. The places on it are in `Tactical.java`,
`FieldInventory.java` and `Hotbar.java`. Icons are white and get their color in the game.

Containers and the creative menu are put together from `tactical_frames_2.png` to `tactical_frames_6.png`: an empty window, a panel, buttons and
a scroll bar, whose middles stretch. `Frames.java` holds their places. Their slots and armor outlines come from the first sheet.

Letters and numbers are our own too, in `textures/gui/tactical_text_2.png` to `tactical_text_6.png`, with corners that are cut a little.
`Lettering.java` writes them. Text with letters that they lack comes from Minecraft's font.
