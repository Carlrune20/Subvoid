package subvoid.sim.faction;

/** The ranks of a group, from the lowest to the highest. Whoever has one takes orders from the next one that someone has at the same site, and then from the head site. */
public enum Rank {
    UNIT("Unit", "U1"),
    OPERATOR("Operator", "O2"),
    /** Leads a squad. */
    VECTOR("Vector", "V3"),
    /** Answers for a site. */
    WARDEN("Warden", "W4"),
    /** Answers for one field in a whole group, such as supply or security. */
    ARBITER("Arbiter", "A5"),
    /** Commands a group. There is one. */
    PRIME("Prime", "P6");

    public final String title;
    /** As it stands in lists. */
    public final String code;

    Rank(String title, String code) {
        this.title = title;
        this.code = code;
    }

    /** Whether others fight under them. */
    public boolean leads() { return compareTo(VECTOR) >= 0; }
}
