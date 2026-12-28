package hmgapi.mods.projextras;

import android.app.Activity;
import android.content.Context;
import java.lang.ref.WeakReference;
import android.content.Intent;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.ViewConfiguration;
import hmgapi.hook.LoadedApp;
import hmgapi.hook.MethodHook;
import hmgapi.hook.ModContext;
import hmgapi.hook.ModEntry;
import hmgapi.hook.Points;

/** Creta Electric 260902. All entry points are declared in mod.json. */
public final class Projection extends ModEntry {
    static final String AA = "com.google.android.projection.sink";
    static final String CP = "com.daudio.app.dipo";
    private static final String LAUNCHED = "hmgapi.mods.projextras.MAP_UPTIME";
    // Android's onNewIntent does not automatically replace Activity.getIntent().
    private WeakReference<Activity> incoming;
    private long incomingAt = -1, lastLaunch = -1;
    private final Press panel = new Press(), phone = new Press();
    private volatile Object receiver, carPlay;
    private volatile boolean connected;
    private boolean installed;
    private long deliveredOnResume = -1; // main thread, same clock as KeyEvent

    @Override public void zygoteInit(final ModContext mod) {
        // Observe the stock selector and lifecycle separately. An automatic
        // request can look like a tap. Neither is a reason to replace a session.
        for (String event : new String[]{"connect", "connectFromBluetooth", "disconnect",
                "cancelConnection", "onWirelessConnected", "onWirelessDisconnected"}) {
            trace(mod, null, "framework.PhoneProjectionService." + event, event);
        }
        mod.hook(null, "framework.HkmcLoader.automotiveService", new MethodHook() {
            @Override protected void afterHookedMethod(Param p) {
                if (p.hasThrowable() || p.getResult() == null || installed) return;
                ClassLoader cl = (ClassLoader) Points.get(null, "framework.HkmcLoader.classLoader", p.getResult());
                if (cl == null) return;
                installed = true;
                dispatcher(mod, cl);
                try { TuneVolume.install(mod, cl); }
                catch (Throwable t) { mod.error("TUNE stays stock", t); }
            }
        });
    }

    // Only a MAP shortcut issued synchronously inside a paired short release.
    // Standalone shortcuts, other buttons, long presses and unrelated broadcasts pass through.
    private void dispatcher(final ModContext mod, final ClassLoader cl) {
        final ThreadLocal<Object> releasing = new ThreadLocal<Object>();
        mod.hook(cl, "framework.ModeKeyDispatcher.broadcastKey", new MethodHook() {
            @Override protected void beforeHookedMethod(Param p) {
                Object[] a = p.args;
                if ((Integer)a[1] != Press.MAP) return;
                releasing.remove();
                if (panel.event((Integer)a[1], (Integer)a[0], (Integer)a[2], (Integer)a[4],
                        (Boolean)a[5], SystemClock.uptimeMillis(), ViewConfiguration.getLongPressTimeout()))
                    releasing.set(p.thisObject);
            }
            @Override protected void afterHookedMethod(Param p) {
                if ((Integer)p.args[1] == Press.MAP) releasing.remove();
            }
        });
        mod.hook(cl, "framework.ModeKeyDispatcher.requestShortcut", new MethodHook() {
            @Override protected void beforeHookedMethod(Param p) {
                if (!Press.SHORTCUT.equals(p.args[0]) || releasing.get() != p.thisObject
                        || !Integer.valueOf(2).equals(p.args[1]) || !Integer.valueOf(3).equals(p.args[2])) return;
                releasing.remove();
                try {
                    Object state = Points.get(cl, "framework.ModeKeyDispatcher.modeState", p.thisObject);
                    if (state == null) return;
                    Object info = Points.call(cl, "framework.ModeManagerState.getModeInfo", state, 0x74);
                    if (info == null || !Boolean.TRUE.equals(Points.call(cl, "framework.ModeInfo.isAvailable", info))) return;
                    Context c = (Context) Points.get(cl, "framework.ModeKeyDispatcher.context", p.thisObject);
                    if (c == null) return;
                    c.startActivity(new Intent().setClassName(AA, AA+".ui.MainActivity")
                            .putExtra(LAUNCHED, SystemClock.uptimeMillis())
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
                    p.setResult(null);
                    mod.log("MAP opened Android Auto");
                } catch (Throwable t) { mod.error("Leaving MAP with the car", t); }
            }
        });
    }

    @Override public void appLoaded(ModContext mod, LoadedApp app) {
        if (AA.equals(app.packageName) && AA.equals(app.processName)) androidAuto(mod, app.classLoader);
        if (CP.equals(app.packageName) && CP.equals(app.processName)) carPlay(mod, app.classLoader);
    }

    @Override public void onEnabled(ModContext mod, boolean enabled) {
        panel.clear(); phone.clear(); TuneVolume.knob.clearPress();
        // ModContext already gates disabled hooks. Preserve active session handles
        // through a live toggle: the services need not repeat sessionStarted/init.
        // Only a new physical key can ask the stock services to do anything.
    }

    private static boolean tap(Object arg) {
        if (!(arg instanceof KeyEvent)) return false;
        KeyEvent e = (KeyEvent)arg;
        return Press.tap(e.getKeyCode(), e.getAction(), e.getFlags(),
                e.getEventTime()-e.getDownTime(), ViewConfiguration.getLongPressTimeout());
    }

    private static long marker(Intent intent) {
        if (intent == null) return -1;
        try { return intent.getLongExtra(LAUNCHED, -1); }
        catch (RuntimeException malformedExtras) { return -1; }
    }

    private boolean maps(ModContext mod, ClassLoader cl) {
        Object svc = receiver;
        if (svc == null || !connected) return false;
        try {
            Points.call(cl, "androidauto.ReceiverService.startNaviView", svc);
            mod.log("MAP sent to Android Auto");
            return true;
        } catch (Throwable t) { mod.error("Android Auto maps unavailable", t); return false; }
    }

    private void androidAuto(final ModContext mod, final ClassLoader cl) {
        mod.hook(cl, "androidauto.ReceiverService.onCreate", new MethodHook() {
            @Override protected void afterHookedMethod(Param p) {
                if (!p.hasThrowable()) { receiver = p.thisObject; connected = false; phone.clear(); }
            }
        });
        mod.hook(cl, "androidauto.SensorSource.init", new MethodHook() {
            @Override protected void afterHookedMethod(Param p) {
                if (!p.hasThrowable()) connected = true;
            }
        });
        mod.hook(cl, "androidauto.ReceiverService.disconnected", new MethodHook() {
            @Override protected void beforeHookedMethod(Param p) {
                connected = false; phone.clear();
            }
        });
        mod.hook(cl, "androidauto.KeyListener.allKeyForService", new MethodHook() {
            @Override protected void beforeHookedMethod(Param p) {
                Object[] a = p.args;
                if (!connected || (Integer)a[3] != Press.MAP) return;
                phone.event((Integer)a[3], (Integer)a[0], (Integer)a[1], (Integer)a[6],
                        (Boolean)a[7], SystemClock.uptimeMillis(), ViewConfiguration.getLongPressTimeout());
            }
        });
        mod.hook(cl, "androidauto.MainActivity.keyUp", new MethodHook() {
            @Override protected void beforeHookedMethod(Param p) {
                if ((Integer)p.args[0] != Press.MAP) return;
                phone.clear();
                if (!tap(p.args[1])) return;
                KeyEvent event = (KeyEvent)p.args[1];
                // Resume can race the activity's delivery of this same release.
                if (event.getEventTime() <= deliveredOnResume || maps(mod, cl)) p.setResult(Boolean.TRUE);
            }
        });
        mod.hook(cl, "androidauto.MainActivity.newIntent", new MethodHook() {
            @Override protected void afterHookedMethod(Param p) {
                incoming = new WeakReference<Activity>((Activity)p.thisObject);
                incomingAt = p.hasThrowable() ? -1 : marker((Intent)p.args[0]);
            }
        });
        mod.hook(cl, "androidauto.MainActivity.resume", new MethodHook() {
            @Override protected void afterHookedMethod(Param p) {
                long now = SystemClock.uptimeMillis();
                Activity activity = (Activity)p.thisObject;
                long launch = incoming != null && incoming.get() == activity
                        ? incomingAt : marker(activity.getIntent());
                incoming = null;
                boolean fresh = launch > lastLaunch && launch <= now;
                if (fresh) lastLaunch = launch;
                if (phone.take(now, launch) && fresh && !p.hasThrowable() && maps(mod, cl))
                    deliveredOnResume = now;
            }
        });
        // No CALL binding or synthesized key. Stock GPM checks foreground, idle
        // Bluetooth and rear view BEFORE consulting stepofspec for its TEL shortcut.
        final ThreadLocal<Long> call = new ThreadLocal<Long>();
        mod.hook(cl, "androidauto.KeyListener.keyForService", new MethodHook() {
            @Override protected void beforeHookedMethod(Param p) {
                call.remove();
                // Observe CALL only. TUNE is handled once in the mode dispatcher.
                if (connected && !(Boolean)p.args[7] && (Integer)p.args[3] == KeyEvent.KEYCODE_CALL &&
                        ((Integer)p.args[1] & Press.CANCELLED) == 0 && "true".equals(mod.settingString("phone_shortcut", "true")))
                    call.set(SystemClock.uptimeMillis());
            }
            @Override protected void afterHookedMethod(Param p) { call.remove(); }
        });
        mod.hook(cl, "androidauto.Util.specStep", new MethodHook() {
            @Override protected void afterHookedMethod(Param p) {
                Long begin = call.get();
                if (begin == null) return;
                call.remove();
                if (!p.hasThrowable() && connected && Integer.valueOf(110).equals(p.getResult())
                        && SystemClock.uptimeMillis()-begin < 250) p.setResult(30);
            }
        });
    }

    private static void trace(final ModContext mod, ClassLoader cl, String point, final String event) {
        if (!Points.has(point)) return;
        try {
            mod.hook(cl, point, new MethodHook() {
                @Override protected void afterHookedMethod(Param p) {
                    // Never record phone identifiers or the exception text.
                    Object[] a = p.args;
                    String type = a.length > 0 && a[0] instanceof Integer
                            ? (" type=" + (Integer) a[0]) : "";
                    String link = a.length == 4 && a[3] instanceof Integer
                            ? (" transport=" + (Integer) a[3]) : "";
                    mod.log("Stock projection " + event + type + link + (p.hasThrowable() ? " failed" : ""));
                }
            });
        } catch (Throwable t) { mod.log("Projection observer unavailable for " + event); }
    }

    private void carPlay(final ModContext mod, final ClassLoader cl) {
        trace(mod, cl, "carplay.CarPlayService.disconnect", "CarPlay service disconnect");
        mod.hook(cl, "carplay.CarPlayService.sessionStarted", new MethodHook() {
            @Override protected void afterHookedMethod(Param p) {
                if (!p.hasThrowable()) carPlay = p.thisObject;
            }
        });
        mod.hook(cl, "carplay.CarPlayService.sessionFinalized", new MethodHook() {
            @Override protected void beforeHookedMethod(Param p) { carPlay = null; }
        });
        // Only the stock no-call notification inside the same CALL release is replaceable.
        // DiPO retains foreground HookSwitch, ringing, active-call and camera decisions.
        final ThreadLocal<Object[]> idle = new ThreadLocal<Object[]>();
        mod.hook(cl, "carplay.DipoService.callKey", new MethodHook() {
            @Override protected void beforeHookedMethod(Param p) {
                idle.remove();
                Object session = carPlay;
                if (session != null && p.args[0] != null && (Integer)p.args[1] == Press.UP
                        && ((Integer)p.args[2] & (Press.CANCELLED | Press.LONG)) == 0
                        && "true".equals(mod.settingString("phone_shortcut", "true")))
                    idle.set(new Object[]{p.args[0], session});
            }
            @Override protected void afterHookedMethod(Param p) { idle.remove(); }
        });
        mod.hook(cl, "carplay.DipoService.noCallMessage", new MethodHook() {
            @Override protected void beforeHookedMethod(Param p) {
                Object[] request = idle.get();
                if (request == null || request[0] != p.thisObject || request[1] != carPlay) return;
                idle.remove();
                try {
                    Points.call(cl, "carplay.DipoService.displayPhone", p.thisObject);
                    p.setResult(null);
                    mod.log("CALL requested CarPlay Phone");
                } catch (Throwable t) { mod.error("Leaving the no-call message with DiPO", t); }
            }
        });
        mod.hook(cl, "carplay.DipoActivity.dispatchKeyEvent", new MethodHook() {
            @Override protected void beforeHookedMethod(Param p) {
                Object service = carPlay;
                if (service == null || !tap(p.args[0])) return;
                try {
                    Points.call(cl, "carplay.CarPlayService.requestUi", service, "maps:");
                    p.setResult(Boolean.TRUE);
                    mod.log("MAP sent to CarPlay");
                } catch (Throwable t) { mod.error("Leaving MAP with CarPlay", t); }
            }
        });
    }
}
