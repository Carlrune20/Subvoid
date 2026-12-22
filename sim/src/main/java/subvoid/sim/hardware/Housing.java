package subvoid.sim.hardware;

import java.util.ArrayList;
import java.util.List;

/** What parts go into. Each has a fixed row of places, and the mainboard decides how many of them work. */
public enum Housing {
    DESKTOP(40, 1, places(1, 2, 2, 1, 2, 1, 1, 2)),
    RACK(60, 1, places(2, 4, 4, 2, 4, 2, 2, 2)),
    /** Keeps most of a blast away from its parts. */
    RUGGED(50, 4, places(1, 2, 4, 1, 2, 1, 1, 1)),
    /** Has its own board, power supply, screen and network card. */
    TERMINAL(60, 1, List.of(Socket.PROCESSOR, Socket.MEMORY, Socket.CARD, Socket.SATA, Socket.BAY, Socket.MEDIA, Socket.USB)),
    /** Has everything it needs. */
    MICROCONTROLLER(60, 1, List.of(Socket.CARD, Socket.USB));

    /** Watts of heat it loses by itself. */
    final int cooling;
    /** What blasts are divided by. */
    final int armor;
    public final List<Socket> places;

    Housing(int cooling, int armor, List<Socket> places) {
        this.cooling = cooling;
        this.armor = armor;
        this.places = places;
    }

    private static List<Socket> places(int processors, int memory, int cards, int coolers, int sata, int m2, int bays, int usb) {
        List<Socket> places = new ArrayList<>(List.of(Socket.BOARD, Socket.SUPPLY));
        int[] counts = {processors, memory, cards, coolers, sata, m2, bays, bays, usb};
        Socket[] sockets = {Socket.PROCESSOR, Socket.MEMORY, Socket.CARD, Socket.COOLER, Socket.SATA, Socket.M2, Socket.BAY, Socket.MEDIA, Socket.USB};
        for (int i = 0; i < counts.length; i++) for (int j = 0; j < counts[i]; j++) places.add(sockets[i]);
        return List.copyOf(places);
    }

    /** Whether parts need a mainboard and a power supply here. */
    public boolean open() { return places.contains(Socket.BOARD); }

    /** Whether something at this place is connected. A board can have fewer sockets than its case has room for. */
    public boolean connected(int place, Part board) {
        int column = switch (places.get(place)) {
            case PROCESSOR -> 0;
            case MEMORY -> 1;
            case CARD -> 2;
            case SATA -> 3;
            case M2 -> 4;
            default -> -1;
        };
        if (!open() || column < 0) return true;
        return board != null && place - places.indexOf(places.get(place)) < board.number(column);
    }
}
