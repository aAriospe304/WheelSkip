package com.ariospe.wheelskip;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.os.PowerManager;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * 无障碍服务：只做一件事 —— 拦截音量键并翻译成滚轮。
 *
 * <p>需要 canRequestFilterKeyEvents；拦截发生在系统音量处理之前，
 * 所以开启后音量键不再调音量，而是向下/向上滚 N 次。
 */
public class WheelAccessibilityService extends AccessibilityService {
    private static final String TAG = "WheelSkip.A11y";
    private static volatile WheelAccessibilityService sInstance;

    /** 当前运行中的无障碍服务实例；未开启时为 null。 */
    public static WheelAccessibilityService getInstance() {
        return sInstance;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;
    }

    @Override
    public void onDestroy() {
        if (sInstance == this) {
            sInstance = null;
        }
        super.onDestroy();
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        sInstance = this;
        ScrollEngine.init(this);
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null) {
            info.flags |= AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
                    | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            setServiceInfo(info);
        }
        Log.i(TAG, "connected");
    }

    @Override
    public boolean onKeyEvent(KeyEvent event) {
        int keyCode = event.getKeyCode();
        if (keyCode != KeyEvent.KEYCODE_VOLUME_DOWN && keyCode != KeyEvent.KEYCODE_VOLUME_UP) {
            return false;
        }
        if (!Prefs.isVolumeKeysEnabled(this)) {
            return false;
        }
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null && !pm.isInteractive()) {
            return false;
        }
        if (isOwnAppForeground()) {
            return false;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            int direction = keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ? 1 : -1;
            ScrollEngine engine = ScrollEngine.get(this);
            if (engine.isReady()) {
                engine.fire(direction, Prefs.getCount(this), Prefs.getInterval(this), null);
            }
        }
        // DOWN / UP 都消费掉，音量不会变化
        return true;
    }

    private boolean isOwnAppForeground() {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            return root != null && getPackageName().contentEquals(root.getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // 不需要监听界面事件
    }

    @Override
    public void onInterrupt() {
    }
}
