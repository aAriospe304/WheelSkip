package com.ariospe.wheelskip;

import android.content.Context;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.ariospe.wheelskip.shizuku.ShizukuManager;

/**
 * 音量键接管（不需要无障碍、不需要 root）：
 * 用 Shizuku 以 shell 身份跑 {@code getevent -l} 旁听音量键，检测到按下后触发滚轮，
 * 并把系统因此产生的音量变化还原。
 */
public final class VolumeKeys {
    private static final String TAG = "WheelSkip.VolKeys";
    private static final long RESTORE_DELAY_MS = 150;

    private static VolumeKeyWatcher sWatcher;
    private static AudioManager sAudio;
    private static Context sContext;
    private static final Handler sHandler = new Handler(Looper.getMainLooper());
    private static volatile int sLastVolume = -1;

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

        VolumeKeyWatcher watcher = new VolumeKeyWatcher(new VolumeKeyWatcher.Listener() {
            @Override
            public void onVolumeKey(boolean down) {
                handleKey(down);
            }
        });
        if (!watcher.start()) {
            Log.w(TAG, "getevent watcher failed to start");
            return;
        }
        sWatcher = watcher;
        Log.i(TAG, "volume key watcher started");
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
        ScrollEngine.get(ctx).fire(down ? 1 : -1, Prefs.getCount(ctx), Prefs.getInterval(ctx), null);
        if (target >= 0) {
            // 音量键同时会调音量：等系统处理完，把音量设回按键前的值
            sHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (sAudio != null) {
                            sAudio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }, RESTORE_DELAY_MS);
        }
    }
}
