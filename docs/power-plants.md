# Power plants

A reactor or a hot well boils water. The steam turns turbines, their shaft turns a [dynamo](#dynamo), and condensers turn the steam back into water,
which a pump sends around again. There is only water and steam, and any water will do. All numbers are a first try and will change with playing.

100 J boil one liter, so 1,000 W of heat make 10 L/s of steam. A bucket holds 1,000 L.

## The simplest plant

Seen from the front. `T` is a steam turbine, `C` a condenser, `D` a dynamo, `P` a pump, `#` a pipe, and `R` the reactor core or the tap of a well.

```
steam pipe    # # # #
              #     #
              #     T T T T D
              R P # C C C C      and a tank beside the water pipe
```

The pump points at `R`. Put water into the tank with buckets, give the pump power, and pull the rods out. The pump needs power before the plant makes any,
so a battery has to be there.

## Pipes

| Block | What it does |
| --- | --- |
| Water pipe, steam pipe | Connect to everything beside them that takes the same. At most 40 L/s get through one pipe, so a second line carries more. A wrench closes one side, so that two lines can run side by side |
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

Stand it on a well of at least 8 upright pipes (the plain steel ones). The deeper the well ends, the more heat it gives: 200 W, and 10 W more for each block below
height 0. If it ends in lava, it gives a quarter more. Wells less than 16 blocks apart share their heat. A tap needs no care.

## Reactor

The core has a grid of 3 by 6 places. Each reactor chamber that touches it, on any side but the front, adds a column, up to 8. Only parts above, below and
beside each other matter:

| Part | What it does |
| --- | --- |
| Fuel rod | Gives 80 W by itself, 240 W with one rod or reflector beside it, then 480, 800 and 1,200 W, all from the same fuel. Lasts two hours with the control rods out |
| Neutron reflector | Counts like a rod for the rods beside it, but makes no heat |
| Water channel | Takes up to 200 W from the rods beside it, and some from the core once that is hot |
| Heat spreader | Passes up to 400 W from rods on to channels on its other sides |

What the channels cannot take heats up the core. Its window shows how much heat the grid makes with the rods out, and how much its channels take.

| Core | What happens |
| --- | --- |
| Below 300 degrees | It holds itself. A layout with enough channels stays here for good |
| 300 to 800 | The channels boil up to 30 percent more than at 300 degrees, but the fuel works harder too, and that by more. Without someone at the control rods it only gets hotter |
| From 800 | Alarm |
| From 1,000 | A water channel bursts every 3 seconds |
| 1,200 | It melts. The core, its chambers and what stands close by are gone |

A plant that runs out of water gets hot too, whatever its layout. The simple one below then takes minutes to reach the alarm. After the rods are in, fuel
still gives a little heat for about a minute.

A simple layout that needs nobody, for about 690 W with four turbines, and one that needs a computer, two chambers, and two rows of turbines:

```
W F W        F W F W F
W F W        F W F W F
W W W        F W F W F
W F W        F W F W F
W F W        F W F W F
W W W        F W F W F
```

## Control by computer

A core named `core` answers `cat /dev/core` with `650 4100 20 100 39`: degrees, watts of heat, steam and water in percent, and how far the control
rods are out. `echo 40 > /dev/core` moves them, and `echo 0 > /dev/core` shuts it down. Out takes 20 seconds, and all the way in takes 2.

This script holds the second layout close to 700 degrees. Put it on a [microcontroller](microcontrollers.md), or in `/etc/service` of a computer. The hotter
the core, the further in go the rods. They also go in when water runs low, or when nobody uses the steam:

```
sleep 2
while true; do
  read heat watts steam water rods < /dev/core
  out=$(( (790 - heat) / 3 ))
  if [ $out -gt 100 ]; then out=100; fi
  if [ $out -lt 0 ]; then out=0; fi
  if [ $water -lt 50 ] || [ $steam -gt 90 ]; then out=0; fi
  echo $out > /dev/core
  sleep 1
done
```

If the chip loses power, the rods stay where they are. Give it a battery of its own.

| Machine | What `cat` says | What `echo` sets, in percent |
| --- | --- | --- |
| Reactor core | degrees, watts, steam, water, rods | how far the rods are out |
| Geothermal tap | L/s, steam, water | |
| Steam turbine | watts, rpm, L/s, valve | its valve |
| Dynamo | watts, rpm, load | the most load |
| Water pump | speed, L/s | its speed |
| Valve, vent | how far it is open, and L/s for the vent | how far it is open |
| Tank | how full it is | |

## In a site

`fill` is the water in a tank, `open` a valve or vent, `speed` a pump, and `valve` a turbine, all in percent. A core has `layout`, with a word for each row, `F`, `W`, `S`, `R` and a dot
for nothing, such as `WFW WFW WWW`, and `rods` and `water` in percent. With `rods` at 0, which is the default, it is cold and safe, and only holds its parts.

Tests: `./gradlew :mod:runGameTest -Ptests=SteamTests`. Pictures: `./gradlew :mod:runShowcase -Pviews=steam- -Pshots=/tmp/shots`.

## Dynamo

A dynamo turns rotation into electricity. Its shaft goes right through, so several can stand in a line, and either direction works.
Power comes out on top.

- It makes 1 W from 10 stress units. A motor needs a little more than that, so the two cannot keep each other going.
- It gives more the faster it turns: at most 1,920 W at its best speed of 240 rpm, where it takes 80 su per rpm. At half the speed it takes
  half as much and gives a quarter. Above 240 rpm it stays under 2,000 W, which is what one wire carries. Use [gears](gears.md) to get a slow shaft up to speed.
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
