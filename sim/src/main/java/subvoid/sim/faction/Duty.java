package subvoid.sim.faction;

import java.util.Locale;

/** What someone does at a site. */
public enum Duty {
    COMMAND, SECURITY, SIGNALS, SYSTEMS, SUPPLY, RESEARCH, MEDICAL, PROVISION;

    public String id() { return name().toLowerCase(Locale.ROOT); }

    static Duty of(String id) { return valueOf(id.toUpperCase(Locale.ROOT)); }
}
