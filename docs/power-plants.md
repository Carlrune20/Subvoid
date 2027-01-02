# Power plants

A reactor or a hot well boils water. The steam turns turbines, their shaft turns a [dynamo](#dynamo), and condensers turn the steam back into water,
which a pump sends around again. There is only water and steam, and any water will do. All numbers are a first try and will change with playing.

1,000 J boil one liter, so 10,000 W of heat make 10 L/s of steam. A bucket holds 1,000 L.

## The simplest plant

Seen from the front. `T` is a steam turbine, `C` a condenser, `D` a dynamo, `P` a pump, `#` a pipe, and `R` the steam generator of a reactor or the tap of a well.

```
steam pipe    # # # #
              #     #
              #     T T T T D
              R P # C C C C      and a tank beside the water pipe
```

The pump points at `R`. Put water into the tank with buckets and give the pump power. The pump needs power before the plant makes any,
so a battery has to be there.

## Pipes

| Block | What it does |
| --- | --- |
| Water pipe, steam pipe, hot water pipe | Connect to everything beside them that takes the same. At most 40 L/s get through one pipe, so a second line carries more. A wrench closes one side, so that two lines can run side by side |
| Water valve, steam valve | Let through as much as they are set to, from 0 to 100 percent |
| Water pump | Brings water in at its back and out at its front, up to 40 L/s with 100 W. A source block of water beside it, such as a lake, fills it too. Boilers are under pressure and only take water from a pump |
| Water tank | Holds 16,000 L. Buckets fill it |
| Steam vent | Lets steam out when there is too much. That water is lost |

## Turbines and condensers

Turbines stand in a row with one shaft. The first one takes the steam from above, up to 25 L/s, and the ones behind it use the same steam again: one gets 40
percent of its heat, two 64, three 78 and four 87. More than four bring nothing. Each row works best at 240 rpm, and slows itself down when nothing holds it.

Steam that no condenser takes is lost with its water, and the row gives 30 percent less. A condenser below or beside a turbine takes 2 L/s for each side that is open to the air,
and 8 L/s for each side that a running [fan](gears.md) blows at. Condensers that touch each other help each other.

## Geothermal tap

Stand it on a well of at least 8 upright pipes (the plain steel ones). The deeper the well ends, the more heat it gives: 2,000 W, and 100 W more for each block below
height 0. If it ends in lava, it gives a quarter more. Wells less than 16 blocks apart share their heat. A tap needs no care.

## Reactor

You build it yourself out of fuel, water and control rods:

- **Fuel** stands in a pool of water. Neutrons only make other fuel react after water has slowed them down, so a fuel assembly reacts with
  another one on the other side of **one block of water**, to the north, south, east and west. Alone it does nothing.
- **Control rods** hang in the water between the fuel and catch the neutrons. All the way in, the reaction stops. Up, it starts.
- **Hot water** goes through the wall to a steam generator, which boils other water for the turbines. The water of the reactor stays in its own loop.

### Building it

1. Build a basin with walls of any solid block and fill it with water. Leave it open at the top. It can have up to 2,048 blocks inside.
2. Put fuel assemblies on its floor with one block of water between them, and click each with up to four fuel rods. They can stand on top of each other.
   A click with an empty hand takes a rod out.
3. Put control rods into the gaps, as high as the fuel. Join their tops with control rod frames, one layer above the fuel, and
   [weld](moving-blocks.md#welding) all of it together, but not to the fuel.
4. Hang it on a **control rod drive**, straight above a frame. The rods need their own height above the fuel to come out. The drive needs power for its magnet, and a turning
   shaft at its left or right end to move, whichever way that turns.
5. Put a **vessel outlet** and a **vessel inlet** into the wall, with their backs in the water. Hot water pipes lead from the outlet to the right side of a **steam generator**, as seen from its front.
   Cooled water leaves on its left. A tank and a pump bring it back to the inlet.
6. The steam generator takes water for the turbines at its back, from a second pump, and gives steam on top.

```
seen from above          seen from the side

. . . . .                    D        rod drive
. F c F .                    |
. c . c .                  = = =      frame
. F c F .                ~ F c F ~    fuel, control rods and water
. . . . .                ~ F c F ~
```

### Heat

Full fuel gives 600 W with one other beside it, 1,800 W with two, 3,600 W with three and 6,000 W with four, for each block of height. Fewer rods in an assembly give less, and also less to those beside it.

| Fuel | What happens |
| --- | --- |
| Below 600 degrees | The hotter it is, the more it gives to the water, so it settles by itself |
| From 600 | A skin of steam forms on it and keeps the water away. It gives less, and only gets hotter until the control rods go in |
| From 750 | Alarm |
| 1,200 | It melts, all the water goes up in steam at once, and what stands close by is gone |

How much it can give depends on its sides that touch water, and on how cold that is. With cool water, three neighbors are safe and four are too many. The
rods come in from above, so the lowest layer works hardest. In a block of nine, put only two rods into the assembly in the middle: then all nine hold with the control rods out,
and give more together than with four.

The water gives heat to the steam generator from 100 degrees on, and as much as the pipes carry at 200. One line of pipes carries 40,000 W, and a second outlet and inlet carry more. At 300 degrees
the water boils away, block by block from the top. Water from the inlet fills it up again. Fuel without water beside it does not react.

Four columns, three high, give 21,600 W of heat, and about 13,000 W of power with four turbines. Nine give up to 62,000 W, which takes more than one row of turbines.

### Control rods and computers

`echo 40 > /dev/rods` pulls the rods of a drive named `rods` out by 40 percent, and `cat /dev/rods` says how far they are out. They can hang anywhere between. When the drive
loses its power, its magnet lets go and they fall in. An outlet named `core` answers `cat /dev/core` with `464 244 19310 100`: degrees of the hottest fuel, degrees of the water, watts of heat, and how much of the water is there, in
percent.

This script keeps the fuel below 600 degrees and gives only as much heat as the turbines use:

```
sleep 2
while true; do
  read fuel water watts level < /dev/core
  out=$(( (590 - fuel) / 2 ))
  calm=$(( (260 - water) * 2 ))
  if [ $calm -lt $out ]; then out=$calm; fi
  if [ $out -gt 100 ]; then out=100; fi
  if [ $out -lt 0 ] || [ $level -lt 90 ]; then out=0; fi
  echo $out > /dev/rods
  sleep 1
done
```

## Control by computer

| Machine | What `cat` says | What `echo` sets, in percent |
| --- | --- | --- |
| Vessel outlet | degrees of the fuel and of the water, watts, water in percent | |
| Control rod drive | how far the rods are out | how far the rods are out |
| Steam generator | L/s, steam, water | |
| Geothermal tap | L/s, steam, water | |
| Steam turbine | watts, rpm, L/s, valve | its valve |
| Dynamo | watts, rpm, load | the most load |
| Water pump | speed, L/s | its speed |
| Valve, vent | how far it is open, and L/s for the vent | how far it is open |
| Tank | how full it is | |

## In a site

`fill` is the water in a tank, `open` a valve or vent, `speed` a pump, and `valve` a turbine, all in percent.
A fuel assembly has `rods` from 0 to 4, a control rod drive has `rods` in percent, and a steam generator has `water` in percent.

Tests: `./gradlew :mod:runGameTest -Ptests=SteamTests`. Pictures: `./gradlew :mod:runShowcase -Pviews=steam- -Pshots=/tmp/shots`.

## Dynamo

A dynamo turns rotation into electricity. Its shaft goes right through, so several can stand in a line, and either direction works.
Power comes out on top.

- It makes 1 W from 10 stress units. A motor needs a little more than that, so the two cannot keep each other going.
- It gives more the faster it turns: at most 19,200 W at its best speed of 240 rpm, where it takes 800 su per rpm. At half the speed it takes
  half as much and gives a quarter. Above 240 rpm it stays under 20,000 W. A usual wire burns at 2,000 W, so a strong dynamo needs several
  wires, or a transformer and [high-voltage cable](high-voltage.md). Use [gears](gears.md) to get a slow shaft up to speed.
- It takes only what is used, and only what its shaft has to spare. A fan or a pulley on the same shaft keeps its speed.
- `cat /dev/dynamo0` answers `1200 240 100`: watts, rpm, and the most load it may take, in percent. `echo 60 > /dev/dynamo0` changes that.

## Solar arrays

A solar array is a foot that holds up to six solar panels. Click it with a panel to put it on, and click the table with a wrench to take one off.
It needs three by three blocks above its foot, two high. Its wires end at the bottom.

- Each panel makes up to 50 W, so a full table makes up to 300 W. Nothing at night, and as much as the sky lets through by day: about 40% under
  gray clouds, a quarter in front of rain, and a tenth of that while it rains.
- It gives most when it faces the sun, which goes from east (90 degrees) over south (180) to west (270). Click it to turn it by 15 degrees, or
  sneak and click to turn it back. One that follows the sun makes about a third more in a day than one that always faces south.
- Whatever stands between a panel and the sun takes its light away, also another table. Glass does not.
- Point a meter at it to see what it gives, where it faces, where the sun is and whether it stands in the shade.
- `cat /dev/solar_array0` answers `135 240`: where it faces and the watts it could give. `echo 135 > /dev/solar_array0` turns it.

The **sun sensor** needs no power, only a data wire. `cat /dev/sun_sensor0` answers `135 90`: where the sun is, and how bright in percent. At night
it says 90, where the sun comes up. With both on one data wire, this script on any microcontroller follows the sun:

```
# Follows the sun
while true; do
  read sun light < /dev/sun_sensor0
  echo $sun > /dev/solar_array0
  sleep 5
done
```

For more tables, name them and add a line for each. In a site, `panels` is how many it starts with and `bearing` where it faces.

## Wind turbines

A wind turbine turns the shaft below it. Put it on a tower of tower shafts, click it with three rotor blades, and lead the turning to a
dynamo at the foot. A wrench takes a blade off again.

| | Wind turbine | Upright wind turbine |
| --- | --- | --- |
| Blades | In front of it, up to three blocks from the middle | Above it, three blocks wide and high |
| At 7 m/s, a usual wind | About 200 W | About 80 W |
| At 12 m/s | About 1,000 W | About 400 W |
| Too fast above | 120 rpm, which is 15 m/s | 200 rpm, which is 25 m/s |

- It turns at 8 rpm for each m/s, from 3 m/s on. A dynamo wants 240 rpm, so gears that make it four times as fast suit most days.
- Twice the wind is eight times the power. The torque stops growing at 16 m/s.
- There is more wind higher up: 6% more for each ten blocks. Walls and hills within 12 blocks take some of it, and so do other turbines. There is
  little under a roof, and none in a closed room.
- Each turbine needs its own dynamo. On one shaft only the fastest of them drives.
- Its force is hard on small gears. In strong wind basic ones wear out, see [tiers](gears.md#tiers). The plain gearbox does not wear.
- Point a meter at it to see the wind that reaches it, its speed, how worn it is, and what is in its way.

**Storms.** Rain brings about 3 m/s more, and thunder another 9. A rotor that turns too fast wears, and after about half a minute one of its blades
breaks. It recovers while it turns slowly or stands still. Hold it with a [brake](gears.md#clutch-gearshift-and-brake) until the storm is over. The
brake holds up to 100 su per rpm and a rotor in a storm pushes with 184, so put it behind the gears, where the shaft is faster and weaker.

The **wind gauge** needs no power, only a data wire. `cat /dev/wind_gauge0` answers `9 12`: the wind now, and the strongest of the last minute, in
m/s. Put it as high as the rotor. With it and the brake on one data wire, this script on any microcontroller looks after the rotor:

```
# Holds the rotor while the wind is too strong
while true; do
  read wind most < /dev/wind_gauge0
  if [ $most -gt 13 ]; then
    echo 1 > /dev/brake0
  else
    echo 0 > /dev/brake0
  fi
  sleep 1
done
```

`/subvoid wind 20` keeps the wind at that strength over open land, and `/subvoid wind auto` lets the weather decide again. In a site, `blades` is how
many a turbine starts with.
