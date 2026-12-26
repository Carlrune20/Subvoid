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
