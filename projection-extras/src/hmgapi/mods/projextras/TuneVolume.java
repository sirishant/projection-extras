package hmgapi.mods.projextras;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import hmgapi.hook.MethodHook;
import hmgapi.hook.ModContext;
import hmgapi.hook.Points;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * The TUNE knob as volume while Android Auto or CarPlay is the source, where the car would
 * otherwise show "Feature Currently Unavailable". In system_server, at the car's key
 * dispatcher (automotive-service.jar):
 *
 * - ModeKeyDispatcher$ModeToKeyListenersMap.sendKeyEventToListenerOfSpecificMode is where a TUNE turn is handed to Android Auto's or CarPlay's key listener,
 *   after every stock route (car screens, voice recognition, calls) has had it. Knob decides.
 * - A turn that becomes volume calls ModeManagerService.handleKeyForModeManager(8 or 9,
 *   {detents}), the volume knob's own call: the same stream, step per detent, volume panel and
 *   "integrated volume" guard. On a thread of its own, outside the listener map's lock.
 * - The dispatcher (for its mModeManagerService) is taken from the first key it sees, on
 *   framework.ModeKeyDispatcher.interceptKey (observe).
 *
 * Fail safe: if anything isn't found, or the volume call fails, TUNE stays stock, logged once.
 */
final class TuneVolume {
    /** a summary of the turns, at most this often (ms) */
    static final long SUMMARY_MS = 10 * 60 * 1000L;

    static ModContext mod;
    static volatile Object dispatcher;
    static volatile Method handleKey;
    static volatile boolean broken;
    static boolean aaSeen, cpSeen;
    static Handler handler;
    static final Knob knob = new Knob();
    /** since the last summary: detents up and down, turns in Android Auto and CarPlay */
    static int detentsUp, detentsDown, turnsAa, turnsCp;
    static boolean summaryPosted;

    static Field service;
    static Method currentMode;

    static void install(ModContext m, ClassLoader cl) throws Exception {
        mod = m;
        service = Points.field(cl, "framework.ModeKeyDispatcher.manager");
        currentMode = Points.method(cl, "framework.ModeManagerService.currentMode");
        handleKey = Points.method(cl, "framework.ModeManagerService.handleKey");
        HandlerThread t = new HandlerThread("hmgapi-tune-volume");
        t.start();
        handler = new Handler(t.getLooper());
        mod.hook(cl, "framework.ModeKeyDispatcher.interceptKey", new MethodHook() {
            @Override
            protected void beforeHookedMethod(Param p) {
                if (dispatcher == null && p.thisObject != null) dispatcher = p.thisObject;
            }
        });
        mod.hook(cl, "framework.ModeKeyListeners.dispatch", new MethodHook() {
            @Override
            protected void beforeHookedMethod(Param p) {
                try {
                    Object[] a = p.args;
                    int keyCode = (Integer) a[4];
                    if (keyCode == Knob.TUNE_ENTER) {
                        int source = (Integer) a[0];
                        long now = SystemClock.uptimeMillis();
                        Knob.Result tap = knob.press(source, (Integer) a[1], (Integer) a[2],
                                (Integer) a[3], (Integer) a[7], (Boolean) a[8],
                                mod.enabled() && ready(), now);
                        if (tap != Knob.PASS) p.setResult(null);
                        if (tap == Knob.TOGGLE) mute(source, now);
                        return;
                    }
                    if (!mod.enabled()) return;
                    if (keyCode != Knob.TUNE_UP && keyCode != Knob.TUNE_DOWN) return;
                    int mode = (Integer) a[0];
                    Knob.Result r = knob.onKey(mode, (Integer) a[1], (Integer) a[2], (Integer) a[3], keyCode,
                            (Integer) a[7], (Boolean) a[8], ready());
                    if (r.what == Knob.What.PASS) return;
                    p.setResult(null);   // Android Auto's / CarPlay's listener never sees it: no "unavailable"
                    if (r.what == Knob.What.VOLUME) volume(r, mode);
                } catch (Throwable t) {
                    fail("TUNE stays the car's: the key hand-off failed", t);
                }
            }
        });
        mod.log("TUNE knob: turn for volume, short tap for stock mute in Android Auto and CarPlay");
    }

    /** the volume call can be made: the dispatcher was seen, and its ModeManagerService has the method */
    static boolean ready() {
        if (broken) return false;
        try {
            return dispatcher != null && service.get(dispatcher) != null;
        } catch (Throwable t) {
            fail("TUNE dispatcher unavailable", t);
            return false;
        }
    }

    // 260902 ModeKeyDispatcher uses action 7 and an empty array for KEYCODE_MUTE.
    // The service filters calls before handing TUNE up to the mode listener.
    static void mute(final int source, final long released) {
        handler.post(new Runnable() {
            @Override public void run() {
                try {
                    if (broken || !mod.enabled() || SystemClock.uptimeMillis() - released >= 250) return;
                    Object mms = service.get(dispatcher);
                    if ((Integer) currentMode.invoke(mms) != source) return;
                    handleKey.invoke(mms, 7, new int[0]);
                    mod.log("TUNE tap requested stock mute in " + (source == Knob.MODE_ANDROID_AUTO ? "AA" : "CarPlay"));
                } catch (Throwable t) {
                    fail("TUNE mute unavailable, leaving keys stock", t);
                }
            }
        });
    }

    static void volume(final Knob.Result r, final int mode) {
        handler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (broken || !mod.enabled()) return;
                    Object mms = service.get(dispatcher);
                    handleKey.invoke(mms, r.action, new int[] { r.count });
                    count(r, mode);
                } catch (Throwable t) {
                    fail("TUNE stays the car's from now on: the volume call failed", t);
                }
            }
        });
    }

    /** on the handler thread: the first turn per source, and a summary at most every 10 min */
    static void count(Knob.Result r, int mode) {
        boolean aa = mode == Knob.MODE_ANDROID_AUTO;
        String src = aa ? "Android Auto" : "CarPlay";
        if (aa ? !aaSeen : !cpSeen) {
            if (aa) aaSeen = true;
            else cpSeen = true;
            mod.log("TUNE knob: first turn in " + src + " is volume " + (r.action == Knob.VOLUME_UP ? "+" : "-") + r.count);
        }
        if (r.action == Knob.VOLUME_UP) detentsUp += r.count;
        else detentsDown += r.count;
        if (aa) turnsAa++;
        else turnsCp++;
        if (!summaryPosted) {
            summaryPosted = true;
            handler.postAtTime(new Runnable() {
                @Override
                public void run() {
                    summaryPosted = false;
                    mod.log("TUNE knob as volume, last 10 min: +" + detentsUp + " / -" + detentsDown + " steps in "
                            + turnsAa + " Android Auto and " + turnsCp + " CarPlay turns");
                    detentsUp = detentsDown = turnsAa = turnsCp = 0;
                }
            }, SystemClock.uptimeMillis() + SUMMARY_MS);
        }
    }

    static synchronized void fail(String what, Throwable t) {
        if (broken) return;
        broken = true;
        if (mod != null) mod.error(what, t);
    }
}
