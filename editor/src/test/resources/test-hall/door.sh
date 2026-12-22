# Opens the door while a sensor sees someone, and closes it two seconds later.
n=9
while true; do
  if cat /dev/sensor_* | grep -q 1; then n=0; else n=$((n + 1)); fi
  if [ $n -lt 4 ]; then echo 1 > /dev/door; else echo 0 > /dev/door; fi
  sleep 0.5
done
