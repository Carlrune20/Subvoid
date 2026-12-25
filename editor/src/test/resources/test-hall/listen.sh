# Watches a lamp by radio
while true; do
  if [ -e /dev/radio_lamp ]; then echo lamp $(cat /dev/radio_lamp); fi
  sleep 1
done
