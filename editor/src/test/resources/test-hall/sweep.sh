# Turns the dish from side to side
while true; do
  for angle in 120 -120; do
    echo $angle > /dev/dish
    sleep 9
  done
done
