package hmgapi.mods.projextras;

/** Host checks for Knob: which TUNE events become volume, the detent count, press/release pairing. */
public final class KnobTest {
    static int checks, failed;

    static void check(boolean ok, String what) {
        checks++;
        if (ok) System.out.println("ok    " + what);
        else {
            failed++;
            System.out.println("FAIL  " + what);
        }
    }

    static final int AA = Knob.MODE_ANDROID_AUTO, CP = Knob.MODE_CARPLAY, FM = 0x01, DOWN = Knob.ACTION_DOWN, UP = Knob.ACTION_UP;
    /** a 1-detent knob event's flags, DOWN and UP (KnobKeyFromMicom: 0x80000 | count << 20, UP adds 0x2000) */
    static final int F1 = 0x180000, F1_UP = 0x182000, F2 = 0x280000, F3 = 0x380000;

    static Knob.Result key(Knob k, int mode, int action, int flags, int device, int code, int repeat, boolean view) {
        return k.onKey(mode, action, flags, device, code, repeat, view, true);
    }

    public static void main(String[] a) {
        Knob k = new Knob();
        Knob.Result r = key(k, AA, DOWN, F1, 8, Knob.TUNE_UP, 1, false);
        check(r.what == Knob.What.VOLUME && r.action == Knob.VOLUME_UP && r.count == 1, "Android Auto, TUNE right 1 detent: volume up 1 (" + r + ")");
        check(key(k, AA, UP, F1_UP, 8, Knob.TUNE_UP, 1, false).what == Knob.What.SWALLOW, "... its release is swallowed too");
        r = key(k, CP, DOWN, F2, 8, Knob.TUNE_DOWN, 2, false);
        check(r.what == Knob.What.VOLUME && r.action == Knob.VOLUME_DOWN && r.count == 2, "CarPlay, TUNE left 2 detents: volume down 2 (" + r + ")");
        check(key(k, CP, UP, F2 | 0x2000, 8, Knob.TUNE_DOWN, 2, false).what == Knob.What.SWALLOW, "... release swallowed");

        // stock everywhere else
        check(key(k, FM, DOWN, F1, 8, Knob.TUNE_UP, 1, false).what == Knob.What.PASS, "FM: TUNE tunes (stock)");
        check(key(k, FM, UP, F1_UP, 8, Knob.TUNE_UP, 1, false).what == Knob.What.PASS, "... and its release is stock");
        check(key(k, AA, DOWN, F1, 8, Knob.TUNE_UP, 1, true).what == Knob.What.PASS, "a car screen used it (view handled): stock");
        check(key(k, AA, UP, F1_UP, 8, Knob.TUNE_UP, 1, true).what == Knob.What.PASS, "... release stock");
        check(key(k, AA, DOWN, 0, 5, Knob.TUNE_UP, 0, false).what == Knob.What.PASS, "not the knob's device: stock");
        check(key(k, AA, UP, 0, 5, Knob.TUNE_UP, 0, false).what == Knob.What.PASS, "... release stock");
        check(key(k, AA, DOWN, 0, 8, 239, 1, false).what == Knob.What.PASS, "the volume knob itself (239): never touched");
        check(key(k, AA, DOWN, 0, 8, 243, 0, false).what == Knob.What.PASS, "turn handler ignores TUNE_ENTER");
        check(k.onKey(AA, DOWN, F1, 8, Knob.TUNE_UP, 1, false, false).what == Knob.What.PASS, "volume call not ready: stock");
        check(k.onKey(AA, UP, F1_UP, 8, Knob.TUNE_UP, 1, false, false).what == Knob.What.PASS, "... release stock");

        // the release follows the press's decision
        key(k, AA, DOWN, F1, 8, Knob.TUNE_UP, 1, false);
        check(key(k, FM, UP, F1_UP, 8, Knob.TUNE_UP, 1, false).what == Knob.What.SWALLOW, "mode changed between press and release: release still swallowed");
        check(key(k, AA, UP, F1_UP, 8, Knob.TUNE_UP, 1, false).what == Knob.What.PASS, "a release with no taken press (the car's release-only resend): stock");
        key(k, AA, DOWN, F1, 8, Knob.TUNE_UP, 1, false);
        key(k, AA, DOWN, F1, 8, Knob.TUNE_DOWN, 1, false);
        check(key(k, AA, UP, F1_UP, 8, Knob.TUNE_DOWN, 1, false).what == Knob.What.SWALLOW
                && key(k, AA, UP, F1_UP, 8, Knob.TUNE_UP, 1, false).what == Knob.What.SWALLOW, "up and down tracked apart");
        check(key(k, AA, 2, F1, 8, Knob.TUNE_UP, 1, false).what == Knob.What.PASS, "other actions: stock");

        // the count
        check(Knob.count(0, F1) == 1 && Knob.count(0, F2) == 2 && Knob.count(0, F3) == 3, "no repeat count: from the knob flags (1, 2, 3)");
        check(Knob.count(0, 0x10000) == 1 && Knob.count(0, 0x20000) == 2 && Knob.count(0, 0x40000) == 3, "the older flag bits too");
        check(Knob.count(2, F1) == 2, "the dispatcher's repeat count wins (it set it from the flags)");
        check(Knob.count(0, 0) == 1, "no count at all: 1, as the car");
        check(Knob.count(0, 0x80000) == 1 && Knob.count(-1, 0x80080000) == 1, "a count flag that decodes to 0 or less: 1");
        check(Knob.count(40, 0) == Knob.MAX_COUNT && Knob.count(0, 0x7f80000) == Knob.MAX_COUNT, "a bad count is capped at " + Knob.MAX_COUNT);
        r = key(k, AA, DOWN, F3, 8, Knob.TUNE_UP, 0, false);
        check(r.count == 3, "Android Auto, 3 detents with no repeat count: volume +3 (" + r + ")");

        for (int m : new int[] {AA, CP}) {
            check(k.press(m, DOWN, 0, 3, 0, false, true, 0) == Knob.SWALLOW, "panel down");
            check(k.press(m, UP, 0, 3, 0, false, true, 135) == Knob.TOGGLE, "one toggle at release");
            check(k.press(m, UP, 0, 3, 0, false, true, 136) == Knob.PASS, "duplicate up");
            check(k.press(m, DOWN, 0, 5, 0, false, true, 0) == Knob.PASS, "steering control");
            check(k.press(m, DOWN, 0, 3, 0, true, true, 0) == Knob.PASS, "view handled");
            check(k.press(m, DOWN, 0, 3, 0, false, false, 0) == Knob.PASS, "no playback service");
            k.press(m, DOWN, 0, 3, 0, false, true, 0);
            k.press(m, DOWN, 0, 3, 1, false, true, 100);
            check(k.press(m, UP, 0, 3, 0, false, true, 150) == Knob.SWALLOW, "repeated");
            k.press(m, DOWN, 0, 3, 0, false, true, 0);
            check(k.press(m, UP, 0, 3, 0, false, true, 500) == Knob.SWALLOW, "long press");
            k.press(m, DOWN, 0, 3, 0, false, true, 0);
            check(k.press(FM, UP, 0, 3, 0, false, true, 150) == Knob.SWALLOW, "source changed");
            k.press(m, DOWN, 0, 3, 0, false, true, 0);
            check(k.press(m, UP, 32, 3, 0, false, true, 150) == Knob.SWALLOW, "cancelled");
        }
        check(k.press(FM, DOWN, 0, 3, 0, false, true, 0) == Knob.PASS, "radio enter");
        System.out.println((failed == 0 ? "ok    " : "FAIL  ") + "Knob: " + checks + " checks, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
