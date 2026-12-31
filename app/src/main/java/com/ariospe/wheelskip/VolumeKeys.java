package com.ariospe.wheelskip;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

import com.ariospe.wheelskip.shizuku.ShizukuManager;

/**
 * 音量键接管（不需要无障碍、不需要 root）：
 * 用 Shizuku 以 shell 身份跑 {@code getevent -l} 旁听音量键，检测到按下后触发滚轮，
 * 并把系统因此产生的音量变化还原（多次还原 + 观察者锁，防止被系统后到的更新覆盖）。
 */
public final class VolumeKeys {
    private static final long KEY_WINDOW_MS = 1000;

    private static VolumeKeyWatcher sWatcher;
    private static AudioManager sAudio;
    private static Context sContext;
    private static ContentObserver sObserver;
    private static final Handler sHandler = new Handler(Looper.getMainLooper());
    private static volatile int sLastVolume = -1;
    private static volatile int sLockTarget = -1;
    private static volatile long sLockUntil;

    private VolumeKeys() {
    }

    public static synchronized void startIfNeeded(Context context) {
        Context ctx = context.getApplicationContext();
        sContext = ctx;
        if (!Prefs.isVolumeKeysEnabled(ctx) || !ShizukuManager.isConnected()) {
            return;
        }
        if (sWatcher != null) {
            return;
        }
        sAudio = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        sLastVolume = sAudio != null ? sAudio.getStreamVolume(AudioManager.STREAM_MUSIC) : -1;
        if (sObserver == null) {
            sObserver = new ContentObserver(sHandler) {
                @Override
                public void onChange(boolean selfChange) {
                    onVolumeChanged();
                }
            };
            try {
                ContentResolver cr = ctx.getContentResolver();
                cr.registerContentObserver(
                        Settings.System.getUriFor("volume_music"), false, sObserver);
            } catch (Throwable ignored) {
            }
        }

        VolumeKeyWatcher watcher = new VolumeKeyWatcher(new VolumeKeyWatcher.Listener() {
            @Override
            public void onVolumeKey(boolean down) {
                handleKey(down);
            }
        });
        if (!watcher.start()) {
            ShizukuManager.log("getevent watcher failed to start");
            return;
        }
        sWatcher = watcher;
        ShizukuManager.log("volume key watcher started");
    }

    public static synchronized void stop() {
        if (sWatcher != null) {
            sWatcher.stop();
            sWatcher = null;
        }
    }

    public static synchronized void setEnabled(Context context, boolean enabled) {
        Prefs.get(context).edit().putBoolean(Prefs.KEY_VOLUME_KEYS, enabled).apply();
        if (enabled) {
            startIfNeeded(context);
        } else {
            stop();
        }
    }

    public static synchronized boolean isRunning() {
        return sWatcher != null;
    }

    private static void handleKey(boolean down) {
        Context ctx = sContext;
        if (ctx == null) {
            return;
        }
        final int target = sLastVolume;
        if (target >= 0) {
            sLockTarget = target;
            sLockUntil = SystemClock.uptimeMillis() + KEY_WINDOW_MS;
        }
        if (sAudio != null) {
            ShizukuManager.log("volkey " + (down ? "down" : "up") + " target=" + target
                    + " cur=" + sAudio.getStreamVolume(AudioManager.STREAM_MUSIC));
        }
        ScrollEngine.get(ctx).fire(down ? 1 : -1, Prefs.getCount(ctx), Prefs.getInterval(ctx), null);
        if (target >= 0) {
            // 系统处理按键后音量会变：立刻还原，并在之后补几次，保证最终音量不变
            restore(target, 0);
            restore(target, 120);
            restore(target, 350);
            restore(target, 700);
        }
    }

    /** 观察者：按键窗口内任何音量变化都立即拉回按键前的值。 */
    private static void onVolumeChanged() {
        if (sAudio == null) {
            return;
        }
        try {
            int current = sAudio.getStreamVolume(AudioManager.STREAM_MUSIC);
            int target = sLockTarget;
            if (target >= 0 && SystemClock.uptimeMillis() < sLockUntil && current != target) {
                sAudio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
                current = target;
            }
            if (SystemClock.uptimeMillis() >= sLockUntil) {
                sLastVolume = current;
            }
        } catch (Throwable ignored) {
        }
    }

    private static void restore(final int target, long delayMs) {
        sHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    if (sAudio != null
                            && sAudio.getStreamVolume(AudioManager.STREAM_MUSIC) != target) {
                        sAudio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
                    }
                    if (SystemClock.uptimeMillis() >= sLockUntil) {
                        sLastVolume = target;
                    }
                } catch (Throwable ignored) {
                }
            }
        }, delayMs);
    }
}
