package com.ariospe.wheelskip.shizuku;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.SystemClock;
import android.util.Log;

import com.ariospe.wheelskip.VolumeKeys;

import java.lang.reflect.Method;

import rikka.shizuku.Shizuku;

/**
 * 管理 Shizuku 授权与注入进程（ShellInjector）。
 * 不再依赖 Shizuku 的 UserService：改为 Shizuku.newProcess 起 app_process。
 */
public final class ShizukuManager {
    private static final String TAG = "WheelSkip.Shizuku";
    public static final int REQUEST_PERMISSION = 4201;
    private static final long RETRY_INTERVAL_MS = 4000;

    public interface StateListener {
        void onStateChanged();
    }

    private static Context sAppContext;
    private static ShellInjector sInjector;
    private static boolean sConnecting;
    private static long sLastAttempt;
    private static boolean sInitialized;
    private static StateListener sListener;
    private static volatile String sLastError = "";

    /** 关键事件同时写到应用外部目录，方便排查（Android/data/com.ariospe.wheelskip/files/wheelskip.log）。 */
    private static void fileLog(String line) {
        Log.i(TAG, line);
        Context ctx = sAppContext;
        if (ctx == null) {
            return;
        }
        try {
            java.io.File dir = ctx.getExternalFilesDir(null);
            if (dir == null) {
                return;
            }
            java.io.File file = new java.io.File(dir, "wheelskip.log");
            java.io.FileWriter w = new java.io.FileWriter(file, true);
            w.write(android.text.format.DateFormat.format("MM-dd HH:mm:ss", System.currentTimeMillis())
                    + " " + line + "\n");
            w.close();
        } catch (Throwable ignored) {
        }
    }

    private ShizukuManager() {
    }

    public static synchronized void init(Context context) {
        if (sInitialized) {
            return;
        }
        sInitialized = true;
        sAppContext = context.getApplicationContext();

        Shizuku.addBinderReceivedListenerSticky(new Shizuku.OnBinderReceivedListener() {
            @Override
            public void onBinderReceived() {
                fileLog("binder received, api=" + serverVersion() + ", uid=" + serverUid());
                notifyState();
            }
        });
        Shizuku.addBinderDeadListener(new Shizuku.OnBinderDeadListener() {
            @Override
            public void onBinderDead() {
                fileLog("binder dead");
                ShellInjector inj = sInjector;
                sInjector = null;
                if (inj != null) {
                    inj.destroy();
                }
                VolumeKeys.stop();
                notifyState();
            }
        });
        Shizuku.addRequestPermissionResultListener(new Shizuku.OnRequestPermissionResultListener() {
            @Override
            public void onRequestPermissionResult(int requestCode, int grantResult) {
                fileLog("permission result code=" + requestCode + " grant=" + grantResult);
                if (requestCode == REQUEST_PERMISSION
                        && grantResult == PackageManager.PERMISSION_GRANTED) {
                    connect();
                }
                notifyState();
            }
        });
    }

    public static void setStateListener(StateListener listener) {
        sListener = listener;
    }

    private static void notifyState() {
        StateListener l = sListener;
        if (l != null) {
            l.onStateChanged();
        }
    }

    /** Shizuku 服务是否在运行（装了 Shizuku 并启动过服务）。 */
    public static boolean isInstalled() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean hasPermission() {
        try {
            return isInstalled() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static void requestPermission() {
        if (!isInstalled()) {
            return;
        }
        try {
            Shizuku.requestPermission(REQUEST_PERMISSION);
        } catch (Throwable t) {
            fileLog("requestPermission failed: " + t);
            sLastError = t.getClass().getSimpleName() + ": " + t.getMessage();
        }
    }

    public static boolean isConnected() {
        ShellInjector inj = sInjector;
        return inj != null && inj.isAlive();
    }

    public static int uid() {
        ShellInjector inj = sInjector;
        return inj != null ? inj.remoteUid() : -1;
    }

    public static String lastError() {
        return sLastError;
    }

    /** 写一行日志到 wheelskip.log（VolumeKeys 等类共用）。 */
    public static void log(String line) {
        fileLog(line);
    }

    /** Shizuku 服务端 API 版本（-1 表示未安装/未连接）。 */
    public static int serverVersion() {
        try {
            return isInstalled() ? Shizuku.getVersion() : -1;
        } catch (Throwable t) {
            return -1;
        }
    }

    /** Shizuku 服务端 uid（正常为 2000 或 0）。 */
    public static int serverUid() {
        try {
            return isInstalled() ? Shizuku.getUid() : -1;
        } catch (Throwable t) {
            return -1;
        }
    }

    /** 反射调用 Shizuku 的私有 newProcess（api 13.1.5 里是 private static）。 */
    public static Process newProcess(String[] cmd, String[] env, String dir) {
        try {
            Method m = Shizuku.class.getDeclaredMethod("newProcess",
                    String[].class, String[].class, String.class);
            m.setAccessible(true);
            return (Process) m.invoke(null, cmd, env, dir);
        } catch (Throwable t) {
            fileLog("newProcess failed: " + t);
            return null;
        }
    }

    /** 启动注入进程（异步、带节流）。 */
    public static void connect() {
        if (sAppContext == null || !hasPermission() || isConnected()) {
            return;
        }
        synchronized (ShizukuManager.class) {
            if (sConnecting) {
                return;
            }
            long now = SystemClock.uptimeMillis();
            if (now - sLastAttempt < RETRY_INTERVAL_MS) {
                return;
            }
            sLastAttempt = now;
            sConnecting = true;
        }
        fileLog("starting injector process...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                ShellInjector injector = new ShellInjector();
                boolean ok = injector.start(sAppContext);
                synchronized (ShizukuManager.class) {
                    sConnecting = false;
                    if (ok) {
                        sInjector = injector;
                        sLastError = "";
                        fileLog("injector ready, uid=" + injector.remoteUid());
                        VolumeKeys.startIfNeeded(sAppContext);
                    } else {
                        sLastError = injector.error();
                        fileLog("injector start failed: " + sLastError);
                    }
                }
                notifyState();
            }
        }, "wheelskip-connect").start();
    }

    /** 注入一次滚轮事件。 */
    public static boolean inject(int x, int y, float vScroll) {
        ShellInjector inj = sInjector;
        return inj != null && inj.inject(x, y, vScroll);
    }
}
