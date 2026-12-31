package com.ariospe.wheelskip;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * 只做一件事：拦截音量键（flagRequestFilterKeyEvents），把它翻译成滚轮。
 *
 * <p>拦截发生在系统音量处理之前，所以音量不变、也不弹音量条。
 * 滚轮注入本身由 Shizuku 注入进程完成，本服务不负责滚动。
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
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null) {
            info.flags |= AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
            setServiceInfo(info);
        }
        ScrollEngine.init(this);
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
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            int direction = keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ? 1 : -1;
            ScrollEngine engine = ScrollEngine.get(this);
            if (engine.isReady()) {
                engine.fire(direction, Prefs.getCount(this), Prefs.getInterval(this), null);
            }
        }
        // DOWN / UP 都消费掉：音量不变，也不会弹音量条
        return true;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // 不监听界面事件
    }

    @Override
    public void onInterrupt() {
    }
}
