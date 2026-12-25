# Closes every door that someone left open.
doors=(door stuck_door)

open() { [ "$(cat /dev/$1)" = 1 ]; }

for d in "${doors[@]}"; do
  if open $d; then
    log "patrol closed $d"
    echo 0 > /dev/$d
  fi
done

# At night it also locks the elevator downstairs.
case $(date +%H) in
  2?|0?) echo 1 > /dev/elevator;;
esac
