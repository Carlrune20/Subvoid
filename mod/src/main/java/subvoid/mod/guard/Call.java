package subvoid.mod.guard;

import java.util.Locale;

/** What guards say. The words are in the language file, a few for each. */
enum Call {
    HUH(3), CHECKING(2), NOTHING(3), QUIET(3), CONTACT(3), STILL_THERE(2), SHOTS(2), COVER(2), MOVING(2), RELOADING(2), HIT(2), MAN_DOWN(2), LEADER_DOWN(2), PANIC(3), PULL_BACK(2), STEADY(2),
    FLANK(2), SUPPRESS(2), LOST(2), SEARCH(2), KILLED(2), CLEAR(2), DARK(2), LIGHTS(2), DOOR(2), REPORT(2), ALARM(2),
    /** Several at once, and what they do. */
    CONTACT_MANY(2), THEY_RELOAD(2), COPY(3), COVERING(2), WOUNDED(2),
    /** Going in together. */
    STACK(2), GO(2), FUNNEL(3), HOLD(2), OTHER_WAY(2),
    /** Over the radio. */
    RADIO_CONTACT(2), ON_WAY(2), STAND_TO(2), ALL_CLEAR(2), ASK_SHUT(2), ASK_OPEN(2), CONTROL_COPY(2), CONTROL_SHUTS(2), CONTROL_OPENS(2), LIFT(2);

    private static final int SHOUT = 40, TALK = 14;

    /** How many ways there are to say it. */
    final int ways;

    Call(int ways) { this.ways = ways; }

    String key() { return "subvoid.guard.call." + name().toLowerCase(Locale.ROOT) + "."; }

    /** How far away it can be heard, in blocks. */
    int reach() {
        return switch (this) {
            case HUH, CHECKING, NOTHING, QUIET, DARK, LIGHTS, DOOR, REPORT, CLEAR, STACK, LIFT, STAND_TO, CONTROL_COPY, CONTROL_SHUTS, CONTROL_OPENS, ON_WAY -> TALK;
            default -> SHOUT;
        };
    }

    /** Whether it cannot wait until others have finished. */
    boolean urgent() { return this == CONTACT || this == CONTACT_MANY || this == GO || this == FUNNEL || this == RADIO_CONTACT || this == LEADER_DOWN || this == MAN_DOWN || this == ALARM; }

    /** How long nobody who heard it says the same again, in ticks. */
    int pause() {
        return switch (this) {
            case CONTACT, CONTACT_MANY -> 60;
            case COPY, COVERING, CONTROL_COPY, CONTROL_SHUTS, CONTROL_OPENS, ASK_SHUT, ASK_OPEN, GO -> 20;
            case RADIO_CONTACT, STAND_TO, ALL_CLEAR -> 600;
            case MAN_DOWN, LEADER_DOWN, FLANK, MOVING, COVER, HIT -> 50;
            case QUIET -> 1200;
            case DARK, LIGHTS, REPORT -> 300;
            default -> 120;
        };
    }
}
