# Turns the dish from side to side. Its gearbox makes a quarter of these angles
# The network needs a moment to find the gearshift
sleep 2
echo turn 480 > /dev/dish_shift
sleep 9
while true; do
  for angle in -960 960; do
    echo turn $angle > /dev/dish_shift
    sleep 9
  done
done
