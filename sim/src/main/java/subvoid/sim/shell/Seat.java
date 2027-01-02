package subvoid.sim.shell;

import java.util.List;
import subvoid.sim.chart.Picture;

/** A monitor with whoever sits at it. It shows one of the sessions of its computer, and more than one can show the same. */
public abstract class Seat {
    /** What it shows. Null before it chose anything, which means the first. */
    private Console shown;

    abstract Computer computer();

    private Console console() { return shown == null ? computer().first() : shown; }

    private boolean on() { return computer().on(); }

    /** Which session it shows, from 1. */
    public final int tty() { return console().number; }

    /** Shows another session, which starts if nobody used it yet. */
    public final void show(int tty) {
        if (tty != tty()) shown = computer().tty(tty);
    }

    public final int columns() { return console().columns(); }

    public final int rows() { return console().rows(); }

    /** Changes the size of the session it shows. Lines already there stay as they are. */
    public final void resize(int columns, int rows) { console().resize(columns, rows); }

    /** Changes each time the screen, the prompt or the editor do, or another session is shown. */
    public final long version() { return console().version(); }

    /** The color someone chose for the screens of the computer, or null. */
    public final Ink ink() { return computer().color(); }

    /** Whether someone is logged in and the shell waits for a command. */
    public final boolean ready() { return on() && console().waiting(); }

    /** Types a line. */
    public final void type(String text) { if (on()) console().type(text, this); }

    /** Presses a key while {@link #keys}: a letter, or a name such as "up" or "enter". */
    public final void key(String key) { if (on()) console().key(key); }

    /** Stops whatever is running. */
    public final void interrupt() { if (on()) console().interrupt(); }

    /** Finishes the last word of a line that is being typed. The result comes as {@link #fill}. */
    public final void complete(String text) { if (on()) console().complete(text); }

    /** Goes back to earlier commands, or forward again if negative. The result comes as {@link #fill}. */
    public final void recall(int by) { if (on()) console().recall(by); }

    public final Computer.Edit edit() { return console().edit(); }

    /** Saves the open file. */
    public final void save(String text) { if (on()) console().save(text); }

    public final void closeEditor() { if (on()) console().closeEditor(); }

    /** What is behind the letters, or null. */
    public final Picture picture() { return console().picture(); }

    /** What the screen shows, from the top. */
    public final List<String> screen() { return console().screen(); }

    /** What stands in front of the line being typed, or null while a script runs without reading. */
    public final String prompt() { return on() ? console().prompt() : null; }

    /** Whether what is typed now should not be shown. */
    public final boolean secret() { return on() && console().secret(); }

    /** Whether something takes the whole screen, so that each key counts by itself. */
    public final boolean keys() { return on() && console().keys(); }

    /** What should stand on the line being typed. It counts anew each time {@link #fills} changes. */
    public final String fill() { return console().fill(); }

    public final int fills() { return console().fills(); }

    final void clear() { console().clear(); }
}
