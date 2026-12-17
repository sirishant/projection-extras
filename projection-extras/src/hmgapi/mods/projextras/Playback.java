package hmgapi.mods.projextras;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.media.AudioManager;
import android.os.IBinder;
import android.os.Parcel;
import android.os.SystemClock;
import android.view.KeyEvent;
import java.lang.reflect.Method;

/** Stock media routes used by ccNC. Keep IPC off the mode listener lock. */
final class Playback {
    private static final long DEADLINE_MS = 1000;
    private static volatile boolean disabled;
    private static Context context;
    private static Object manager;
    private static Method mode;

    static synchronized boolean ready() {
        if (disabled || TuneVolume.dispatcher == null) return false;
        if (mode != null) return true;
        try {
            context = (Context) TuneVolume.context.get(TuneVolume.dispatcher);
            manager = TuneVolume.service.get(TuneVolume.dispatcher);
            if (context == null || manager == null) return false;
            mode = TuneVolume.currentMode;
            return true;
        } catch (Throwable t) {
            fail(t);
            return false;
        }
    }

    static void fail(Throwable t) {
        disabled = true;
        TuneVolume.mod.error("TUNE playback unavailable, future presses stay stock", t);
    }

    private static boolean current(int source, long start) throws Exception {
        return !disabled && TuneVolume.mod.enabled() && (Integer) mode.invoke(manager) == source
                && SystemClock.uptimeMillis() - start < DEADLINE_MS;
    }

    static void toggle(final int source, final long start) {
        TuneVolume.handler.post(new Runnable() {
            public void run() {
                try {
                    if (!current(source, start)) return;
                    if (source == Knob.MODE_ANDROID_AUTO) {
                        AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
                        int code = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
                        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
                        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
                        TuneVolume.mod.log("TUNE tap: Android Auto play/pause requested");
                    } else if (source == Knob.MODE_CARPLAY) {
                        new CarPlay(start).bind();
                    }
                } catch (Throwable t) { fail(t); }
            }
        });
    }

    // One bounded connection per tap. No queued command after disconnect or source change.
    private static final class CarPlay implements ServiceConnection, Runnable {
        final long start;
        boolean bound;
        CarPlay(long start) { this.start = start; }

        void bind() {
            Intent intent = new Intent("android.intent.action.REMOTE_CARPLAY_SERVICE")
                    .setPackage("com.daudio.app.dipo");
            bound = context.bindService(intent, this, Context.BIND_AUTO_CREATE);
            if (!bound) {
                context.unbindService(this);
                throw new IllegalStateException("CarPlay remote unavailable");
            }
            TuneVolume.handler.postAtTime(this, start + DEADLINE_MS);
        }

        public void onServiceConnected(ComponentName name, final IBinder remote) {
            TuneVolume.handler.post(new Runnable() {
                public void run() {
                    if (!bound) return;
                    try {
                        if (!current(Knob.MODE_CARPLAY, start)) return;
                        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
                        try {
                            data.writeInterfaceToken("com.hkmc.remote.media.IRemoteCarPlayService");
                            data.writeInt(3); // sendCommand(PLAY_PAUSE, 0)
                            data.writeInt(0);
                            if (!remote.transact(1, data, reply, 0))
                                throw new IllegalStateException("CarPlay command rejected");
                            reply.readException();
                            TuneVolume.mod.log("TUNE tap: CarPlay play/pause requested");
                        } finally {
                            data.recycle();
                            reply.recycle();
                        }
                    } catch (Throwable t) { fail(t); }
                    finally { CarPlay.this.run(); }
                }
            });
        }

        public void onServiceDisconnected(ComponentName name) { TuneVolume.handler.post(this); }

        public void run() {
            if (!bound) return;
            bound = false;
            TuneVolume.handler.removeCallbacks(this);
            try { context.unbindService(this); }
            catch (Throwable t) { fail(t); }
        }
    }
}
