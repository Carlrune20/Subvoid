package subvoid.sim.shell;

import java.util.List;
import subvoid.sim.shell.Computer.Edit;

/** The screen of another computer, as far as it has come over the network. */
interface Mirror {
    List<String> screen();
    String prompt();
    boolean secret();
    boolean keys();
    Edit edit();
    String fill();
    int fills();

    /** Passes on what someone does at the keyboard. */
    void tell(String message);
}
