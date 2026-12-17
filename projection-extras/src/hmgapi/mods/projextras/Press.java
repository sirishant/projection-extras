package hmgapi.mods.projextras;

/** One physical MAP press, one delivery. All clocks are monotonic milliseconds. */
final class Press {
    static final int MAP = 260;
    static final String SHORTCUT = "com.hkmc.intent.action.MAP_SHORTCUT";
    static final int UP = 1, DOWN = 0, LONG = 0x80, CANCELLED = 0x20 | 0x100 | 0x4000; // GPM rejects 0x4000 too
    private long down = -1, pending = -1;
    private boolean held;

    synchronized void clear() { down = pending = -1; held = false; }

    static boolean tap(int key, int action, int flags, long duration, int timeout) {
        return key == MAP && action == UP && (flags & (CANCELLED | LONG)) == 0
                && duration >= 0 && duration < timeout;
    }

    synchronized boolean event(int key, int action, int flags, int repeat, boolean handled,
                               long now, int timeout) {
        if (key != MAP) return false;
        if (action == DOWN) {
            if (repeat == 0) { clear(); down = now; }
            if (handled || repeat != 0 || (flags & (LONG | CANCELLED)) != 0) held = true;
            return false;
        }
        boolean valid = down >= 0 && !held && !handled && repeat == 0
                && tap(key,action,flags,now-down,timeout);
        down = -1;
        pending = valid ? now : -1;
        return valid;
    }

    synchronized boolean take(long now, long launched) {
        long at = pending;
        pending = -1;
        // The Intent is only a correlation hint. Require an independent stock
        // service release from this same press, allowing cross-process scheduling skew.
        return at >= 0 && now >= at && now - at <= 2000 && launched >= 0
                && launched <= now && now - launched <= 2000 && Math.abs(launched - at) <= 300;
    }
}
