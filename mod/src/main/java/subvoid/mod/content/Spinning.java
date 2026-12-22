package subvoid.mod.content;

/** Something with a part that clients draw turning. */
public interface Spinning {
    /** Speed on the client. The sign gives the direction. */
    double rpm();
}
