package com.ariospe.wheelskip.shizuku;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;

import rikka.shizuku.Shizuku;

/** 管理 Shizuku 授权与 UserService 绑定（带超时重试，避免一直卡在「正在连接」）。 */
public final class ShizukuManager {
    private static final String TAG = "WheelSkip.Shizuku";
    public static final int REQUEST_PERMISSION = 4201;
    private static final long BIND_TIMEOUT_MS = 5000;

    public interface StateListener {
        void onStateChanged();
    }

    private static Context sAppContext;
    private static IInputService sService;
    private static long sBindTime;
    private static boolean sBinding;
    private static boolean sInitialized;
    private static StateListener sListener;
    private static volatile String sLastError = "";
    private static Shizuku.UserServiceArgs sArgs;

    /** 把关键事件同时写到应用外部目录，方便排查（Android/data/com.ariospe.wheelskip/files/wheelskip.log）。 */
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

    private static final ServiceConnection CONNECTION = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            sBinding = false;
            sService = IInputService.Stub.asInterface(binder);
            sLastError = "";
            fileLog("user service connected, uid=" + uid());
            notifyState();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            sBinding = false;
            sService = null;
            fileLog("user service disconnected");
            notifyState();
        }
    };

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
                sService = null;
                sBinding = false;
                notifyState();
            }
        });
        Shizuku.addRequestPermissionResultListener(new Shizuku.OnRequestPermissionResultListener() {
            @Override
            public void onRequestPermissionResult(int requestCode, int grantResult) {
                fileLog("permission result code=" + requestCode + " grant=" + grantResult);
                if (requestCode == REQUEST_PERMISSION
                        && grantResult == PackageManager.PERMISSION_GRANTED) {
                    bind();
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
            Log.e(TAG, "requestPermission failed", t);
            sLastError = t.getClass().getSimpleName() + ": " + t.getMessage();
        }
    }

    public static boolean isConnected() {
        return sService != null;
    }

    public static IInputService getService() {
        return sService;
    }

    public static int uid() {
        IInputService s = sService;
        if (s == null) {
            return -1;
        }
        try {
            return s.getUid();
        } catch (Throwable t) {
            return -1;
        }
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

    public static String lastError() {
        return sLastError;
    }

    public static void bind() {
        if (sAppContext == null || !hasPermission() || sService != null) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (sBinding && now - sBindTime < BIND_TIMEOUT_MS) {
            return;
        }
        sBinding = true;
        sBindTime = now;
        try {
            if (sArgs == null) {
                sArgs = new Shizuku.UserServiceArgs(
                        new ComponentName(sAppContext, InputService.class))
                        .daemon(false)
                        .processNameSuffix("wheelskip")
                        .debuggable(false)
                        .version(1);
            }
            Shizuku.bindUserService(sArgs, CONNECTION);
            fileLog("bindUserService requested");
        } catch (Throwable t) {
            sBinding = false;
            sLastError = t.getClass().getSimpleName() + ": " + t.getMessage();
            fileLog("bindUserService failed: " + t);
        }
    }
}
