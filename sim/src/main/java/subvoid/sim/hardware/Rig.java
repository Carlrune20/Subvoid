package subvoid.sim.hardware;

/** Decides from tick to tick whether a computer can run, from its power and its temperature. */
public final class Rig {
    /** In degrees. A computer that gets too hot waits until it is cool again. */
    private static final double ROOM = 20, SLOW = 80, OFF = 100, COOL = 50;
    /** Degrees above the room when it makes exactly as much heat as it can lose. */
    private static final double RISE = 60;
    /** How much of the way to its final temperature it goes in a tick. */
    private static final double SPEED = 0.005, LOAD_SPEED = 0.05;
    private static final int TRIP_TICKS = 100;

    /** Why it is off, or that it is running. */
    public enum State { RUNNING, SWITCHED_OFF, INCOMPLETE, NO_POWER, OVERLOADED, OVERHEATED }

    private Build build;
    public boolean switchedOn = true;
    private double temperature = ROOM, load;
    private State state = State.NO_POWER;
    private int starved, tripped;
    private boolean powered, overheated;

    public Rig(Build build) { this.build = build; }

    public Build build() { return build; }

    public void build(Build build) { this.build = build; }

    public State state() { return state; }

    public double temperature() { return temperature; }

    public void temperature(double temperature) { this.temperature = temperature; }

    /** Milliwatts it uses right now. */
    public long draw() { return build.constant() + (long) (build.working() * load); }

    /** Milliwatts it asks for. A computer that waits for power asks for as much as it needs to start. */
    public long demand() { return switchedOn && build.problem() == null && !overheated && tripped == 0 ? draw() : 0; }

    public void powered(long received) { powered = demand() > 0 && received * 2 >= demand(); }

    /** Steps for this tick. A hot processor slows down. */
    public int steps() { return temperature > SLOW ? build.steps() / 2 : build.steps(); }

    /**
     * Works for one tick.
     *
     * @param used how much of its steps it used, from 0 to 1
     * @return true if it got so hot in this tick that it shut down
     */
    public boolean tick(double used) {
        boolean running = state == State.RUNNING;
        load += ((running ? used : 0) - load) * LOAD_SPEED;
        double heat = running ? draw() : 0;
        temperature += (ROOM + RISE * heat / build.cooling() - temperature) * SPEED;
        boolean shutDown = running && temperature >= OFF;
        if (shutDown) overheated = true;
        else if (temperature < COOL) overheated = false;
        if (tripped > 0) tripped--;
        else if (running && draw() > build.supply()) tripped = TRIP_TICKS;
        starved = powered ? 0 : starved + 1;
        state = !switchedOn ? State.SWITCHED_OFF : build.problem() != null ? State.INCOMPLETE : overheated ? State.OVERHEATED : tripped > 0 ? State.OVERLOADED
                : powered || running && starved <= build.hold() ? State.RUNNING : State.NO_POWER;
        return shutDown;
    }

    /** Damage to each part of this origin from a pulse, measured like {@link #shock}. */
    public static int pulse(Origin origin, double strength) { return (int) Math.round(origin.pulse * strength); }

    /** Damage to each part of this origin from a blast. 1 is right next to it. */
    public static int shock(Housing housing, Origin origin, double strength) { return (int) Math.round(origin.shock * strength / housing.armor); }

    /** Damage to a processor that shut down from heat. */
    public static int burn(Origin origin) { return origin == Origin.INDUSTRIAL ? 0 : 10; }
}
