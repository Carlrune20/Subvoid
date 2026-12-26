# Power plants

## Dynamo

A dynamo turns rotation into electricity. Its shaft goes right through, so several can stand in a line, and either direction works.
Power comes out on top.

- It makes 1 W from 10 stress units. A motor needs a little more than that, so the two cannot keep each other going.
- It gives more the faster it turns: at most 80 su per rpm, which is 1,920 W at its best speed of 240 rpm. Above that it stays under
  2,000 W, which is what one wire carries. Use [gears](gears.md) to get a slow shaft up to speed.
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
