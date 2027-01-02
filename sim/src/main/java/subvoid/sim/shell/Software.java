package subvoid.sim.shell;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Programs that people find on disks. Each disk holds one package for {@code pkg install}. */
public enum Software {
    MAP("Surveyor map", Disk.Kind.FLASH, "A map of the land with its areas and sites. Type map, and ? shows the keys.", Map.of("bin/map", Lodestar.PROGRAM + "map\n")),
    LIFT("Elevator controller", Disk.Kind.CD, "Shows where every elevator is, and sends them to a floor.", Map.of("bin/lift", """
            # Elevator controller. lift shows a menu, and lift NAME FLOOR goes there at once.
            find() { lifts=(); for d in $(devices | grep ' elevator ' | cut -d ' ' -f 1); do lifts+=($d); done; }
            find
            if [ $# -eq 2 ]; then echo $2 > /dev/$1; exit; fi
            while true; do
              clear
              find
              echo "ELEVATOR CONTROL"
              echo
              n=0
              for d in "${lifts[@]}"; do
                n=$((n + 1))
                floor=$(cat /dev/$d)
                if [ $floor = 0 ]; then floor=moving; else floor="floor $floor"; fi
                printf '%2d  %-20s %s\\n' $n $d "$floor"
              done
              if [ $n -eq 0 ]; then echo "No elevator is on the network."; exit 1; fi
              echo
              echo -n "Elevator and floor, such as 1 2. Enter looks again, q leaves: "
              read which floor
              if [ "$which" = q ]; then clear; exit 0; fi
              if [ -n "$floor" ]; then
                d=${lifts[which - 1]}
                if [ -n "$d" ]; then echo $floor > /dev/$d; fi
              fi
            done
            """)),
    RADAR("Radar", Disk.Kind.CD, "Watches every motion sensor on the network, and remembers who was seen last.", Map.of("bin/radar", """
            # Shows every sensor, and for how long nobody was there.
            seen=()
            while true; do
              clear
              echo "RADAR   $(date)"
              echo
              n=0
              for d in $(devices | grep sensor | cut -d ' ' -f 1); do
                if [ "$(cat /dev/$d)" != 0 ]; then
                  seen[n]=$SECONDS
                  printf '%-20s ((( * )))\\n' $d
                elif [ -n "${seen[n]}" ]; then
                  printf '%-20s   . %ds ago\\n' $d $((SECONDS - seen[n]))
                else
                  printf '%-20s   .\\n' $d
                fi
                n=$((n + 1))
              done
              if [ $n -eq 0 ]; then echo "No sensor is on the network."; fi
              echo
              echo "^C leaves"
              sleep 1
            done
            """)),
    WATCHMAN("Watchman", Disk.Kind.FLOPPY, "Runs in the background and writes in the log when a door opens or a sensor sees someone.", Map.of("service/watchman", """
            # Writes in the log what changes. watchman shows what it saw.
            names=()
            before=()
            while true; do
              n=0
              for d in $(devices | grep -v ' micro ' | grep -v ' computer ' | cut -d ' ' -f 1); do
                now=$(cat /dev/$d)
                case $now in
                  0|1)
                    if [ "${names[n]}" = $d ] && [ "${before[n]}" != $now ]; then
                      if [ $now = 1 ]; then echo "$d is on"; else echo "$d is off"; fi
                    fi
                    names[n]=$d
                    before[n]=$now
                    n=$((n + 1));;
                esac
              done
              sleep 1
            done
            """, "bin/watchman", "log | grep 'watchman: ' | tail -n ${1:-15}\n")),
    SAFE("Safecracker", Disk.Kind.FLOPPY, "A game. Find the four digits before the alarm goes off.", Map.of("bin/safe", """
            # Find the code of a safe. A digit in the right place clicks, and one in the wrong place scrapes.
            code=''
            while [ ${#code} -lt 4 ]; do
              d=$((RANDOM % 10))
              case $code in *$d*) ;; *) code+=$d;; esac
            done
            clear
            echo "SAFECRACKER"
            echo "Four different digits, and eight tries before the alarm."
            for try in 1 2 3 4 5 6 7 8; do
              guess=''
              while [ ${#guess} -ne 4 ]; do
                echo -n "Try $try: "
                read guess
                if [ "$guess" = q ]; then exit 1; fi
              done
              clicks=0
              scrapes=0
              for i in 0 1 2 3; do
                d=${guess:i:1}
                if [ "$d" = ${code:i:1} ]; then clicks=$((clicks + 1))
                else case $code in *$d*) scrapes=$((scrapes + 1));; esac
                fi
              done
              if [ $clicks -eq 4 ]; then echo "The door swings open after $try tries."; exit 0; fi
              echo "  clicks: $clicks   scrapes: $scrapes"
            done
            echo "ALARM. The code was $code."
            exit 1
            """));

    public final String title;
    public final Disk.Kind kind;
    private final String about;
    private final Map<String, String> files;

    Software(String title, Disk.Kind kind, String about, Map<String, String> files) {
        this.title = title;
        this.kind = kind;
        this.about = about;
        this.files = files;
    }

    /** What pkg calls it. */
    public String id() { return name().toLowerCase(Locale.ROOT); }

    /** What is on a new disk of it. */
    public Map<String, String> contents() {
        TreeMap<String, String> all = new TreeMap<>();
        String folder = Packages.FOLDER + "/" + id() + "/";
        files.forEach((path, text) -> all.put(folder + path, text));
        all.put(folder + Packages.ABOUT, title + "\n" + about + "\n");
        return all;
    }

    /** The files of a computer that has it installed. */
    public Map<String, String> installed() {
        TreeMap<String, String> all = new TreeMap<>();
        files.forEach((path, text) -> all.put(Packages.place(path), text));
        all.put(Packages.RECORDS + "/" + id(), String.join("\n", all.keySet()) + "\n");
        return all;
    }

    /** A new disk of it. */
    public Disk disk() {
        Disk disk = new Disk(kind, Map.of());
        disk.fill(contents());
        disk.label(id());
        return disk;
    }
}
