package hmgapi.mods.projextras;

/**
 * What to do with one TUNE key event at the car's hand-off to a mode's key listener
 * (ModeKeyDispatcher$ModeToKeyListenersMap.sendKeyEventToListenerOfSpecificMode). Pure logic,
 * no Android: TuneVolume calls it from the hook, the host tests call it directly.
 *
 * A TUNE turn gets there only when nothing before it took it: no car screen used it (view
 * handled), no voice recognition or input priority owner, and no call (the car blocks TUNE in a
 * call before this point). With Android Auto (mode 0x74) or CarPlay (0x73) as the source, stock
 * would show "Feature Currently Unavailable": that turn becomes the volume knob's own step.
 *
 * Decided on the press (DOWN); its release (UP) follows the press's decision, so the listener
 * always sees both or neither, even if the mode changes in between.
 */
public final class Knob {
    /** KeyEvent TUNE_UP / TUNE_DOWN on Gen5W (the TUNE knob turned right / left) */
    public static final int TUNE_UP = 223, TUNE_DOWN = 224;
    /** the MICOM knobs' input device */
    public static final int DEVICE_KNOB = 8;
    /** ModeConstants.ModeType: DIPO (CarPlay), GPM (Android Auto) */
    public static final int MODE_CARPLAY = 0x73, MODE_ANDROID_AUTO = 0x74;
    public static final int ACTION_DOWN = 0, ACTION_UP = 1;
    /** ModeManagerService.handleKeyForModeManager: the volume knob's up / down */
    public static final int VOLUME_UP = 8, VOLUME_DOWN = 9;
    /** the knob sends 1-3 detents per event; anything above this is a bad decode */
    static final int MAX_COUNT = 5;

    // 260902 logs show device 3 (front panel) for a push and device 8 for turns.
    public static final int TUNE_ENTER = 243, DEVICE_PANEL = 3;
    static final int MAX_TAP_MS = 500;
    public enum What { PASS, VOLUME, SWALLOW, TOGGLE }
    static final Result TOGGLE = new Result(What.TOGGLE, 0, 0);
    private int pressedMode;
    private long since;

    synchronized void clearPress() { pressedMode = 0; }

    /** Claim only an unused panel press. Never toggle on repeats, cancellation or a source change. */
    synchronized Result press(int mode, int action, int flags, int device, int repeats,
            boolean handled, boolean available, long now) {
        if (device != DEVICE_PANEL) return PASS;
        if (action == ACTION_DOWN) {
            if (repeats == 0) {
                pressedMode = available && projection(mode) && !handled && flags == 0 ? mode : 0;
                since = now;
            } else if (pressedMode != 0) {
                pressedMode = -1;
            }
            return pressedMode == 0 ? PASS : SWALLOW;
        }
        if (action != ACTION_UP || pressedMode == 0) return PASS;
        int prior = pressedMode;
        pressedMode = 0;
        return prior > 0 && mode == prior && available && !handled && repeats == 0 && flags == 0
                && now >= since && now - since < MAX_TAP_MS ? TOGGLE : SWALLOW;
    }

    /** the result for one event: what, and for VOLUME the handleKeyForModeManager action and count */
    public static final class Result {
        public final What what;
        public final int action, count;

        Result(What what, int action, int count) {
            this.what = what;
            this.action = action;
            this.count = count;
        }

        @Override
        public String toString() {
            return what == What.VOLUME ? "VOLUME " + action + " x" + count : what.toString();
        }
    }

    static final Result PASS = new Result(What.PASS, 0, 0), SWALLOW = new Result(What.SWALLOW, 0, 0);

    /** a press of TUNE_UP / TUNE_DOWN went to volume: its release is swallowed too */
    private boolean takenUp, takenDown;

    /** the detent count: the dispatcher's own (repeatCount, set from the flags for the knob), else from the flags */
    public static int count(int repeatCount, int flags) {
        int n = repeatCount > 0 ? repeatCount : fromFlags(flags);
        if (n < 1) n = 1;
        return Math.min(n, MAX_COUNT);
    }

    /** KnobKeyFromMicom.getKnobCountFromFlag (the same on 260430 and 260902) */
    static int fromFlags(int flags) {
        if ((flags & 0x10000) != 0) return 1;
        if ((flags & 0x20000) != 0) return 2;
        if ((flags & 0x40000) != 0) return 3;
        if ((flags & 0x80000) != 0) return flags >> 20;
        return 1;
    }

    static boolean projection(int mode) {
        return mode == MODE_ANDROID_AUTO || mode == MODE_CARPLAY;
    }

    /**
     * One event. ready: the volume call can be made (the car's ModeManagerService was found);
     * when it can't, every press stays stock.
     */
    public synchronized Result onKey(int mode, int action, int flags, int deviceId, int keyCode,
            int repeatCount, boolean viewHandled, boolean ready) {
        if (keyCode != TUNE_UP && keyCode != TUNE_DOWN) return PASS;
        boolean up = keyCode == TUNE_UP;
        if (action == ACTION_DOWN) {
            boolean take = ready && projection(mode) && deviceId == DEVICE_KNOB && !viewHandled;
            if (up) takenUp = take;
            else takenDown = take;
            return take ? new Result(What.VOLUME, up ? VOLUME_UP : VOLUME_DOWN, count(repeatCount, flags)) : PASS;
        }
        if (action == ACTION_UP) {
            boolean taken = up ? takenUp : takenDown;
            if (up) takenUp = false;
            else takenDown = false;
            return taken ? SWALLOW : PASS;
        }
        return PASS;
    }
}
