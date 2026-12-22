package subvoid.sim.shell;

/**
 * A place in or on a computer that a disk can be in.
 *
 * @param type what its name in {@code /dev} starts with
 * @param disk what is in it, or null
 * @param eject pushes the disk out, or null if someone has to open the computer for that
 */
public record Drive(String type, Disk disk, Runnable eject) {
    /** A drive that only this kind of disk fits, built into the computer. */
    public static Drive fixed(Disk disk) { return new Drive(disk.kind.folder, disk, null); }

    /** For {@code ls -l /dev}. */
    String title() { return disk == null ? type + " drive" : disk.kind.title; }

    /** What the firmware says about it. */
    String state() {
        if (disk == null) return "empty";
        return Lodestar.starts(disk) ? disk.kind.fixed() ? "system" : "install disk" : Lodestar.damaged(disk) ? "system damaged" : disk.blank() ? "blank" : "no system";
    }
}
