package com.ariospe.wheelskip.shizuku;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.util.Log;

import rikka.shizuku.Shizuku;

/** 管理 Shizuku 授权与 UserService 绑定。 */
public final class ShizukuManager {
    private static final String TAG = "WheelSkip.Shizuku";
    public static final int REQUEST_PERMISSION = 4201;

    public interface StateListener {
        void onStateChanged();
    }

    private static Context sAppContext;
    private static IInputService sService;
    private static boolean sBinding;
    private static boolean sInitialized;
    private static StateListener sListener;

    private static final ServiceConnection CONNECTION = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            sBinding = false;
            sService = IInputService.Stub.asInterface(binder);
            Log.i(TAG, "user service connected, uid=" + uid());
            notifyState();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            sBinding = false;
            sService = null;
            Log.w(TAG, "user service disconnected");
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
                Log.i(TAG, "binder received");
                notifyState();
            }
        });
        Shizuku.addBinderDeadListener(new Shizuku.OnBinderDeadListener() {
            @Override
            public void onBinderDead() {
                Log.w(TAG, "binder dead");
                sService = null;
                sBinding = false;
                notifyState();
            }
        });
        Shizuku.addRequestPermissionResultListener(new Shizuku.OnRequestPermissionResultListener() {
            @Override
            public void onRequestPermissionResult(int requestCode, int grantResult) {
                Log.i(TAG, "permission result code=" + requestCode + " grant=" + grantResult);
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

    public static void bind() {
        if (sService != null || sBinding || !hasPermission() || sAppContext == null) {
            return;
        }
        sBinding = true;
        try {
            Shizuku.UserServiceArgs args = new Shizuku.UserServiceArgs(
                    new ComponentName(sAppContext, InputService.class))
                    .daemon(false)
                    .processNameSuffix("wheelskip")
                    .debuggable(false)
                    .version(1);
            Shizuku.bindUserService(args, CONNECTION);
            Log.i(TAG, "bindUserService requested");
        } catch (Throwable t) {
            sBinding = false;
            Log.e(TAG, "bindUserService failed", t);
        }
    }
}
