package com.ariospe.wheelskip.shizuku;

import android.os.Build;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;

import java.lang.reflect.Method;

/**
 * 真正干活的注入服务：由 Shizuku 以 shell(uid 2000) 身份拉起，
 * 因此持有 INJECT_EVENTS 权限，可以调用隐藏的 InputManager.injectInputEvent()。
 *
 * <p>注入的事件与 scrcpy 的滚轮完全同构：
 * ACTION_SCROLL + SOURCE_MOUSE + AXIS_VSCROLL。
 */
public class InputService extends IInputService.Stub {
    private static final String TAG = "WheelSkip.Input";

    private static Object sManager;
    private static Method sInject;

    public InputService() {
        Log.i(TAG, "InputService created, pid=" + Process.myPid() + ", uid=" + Process.myUid());
    }

    @Override
    public int getUid() {
        return Process.myUid();
    }

    @Override
    public boolean scroll(int x, int y, float vScroll, int displayId) {
        MotionEvent event = null;
        try {
            event = buildScrollEvent(x, y, vScroll, displayId);
            return inject(event);
        } catch (Throwable t) {
            Log.e(TAG, "scroll failed", t);
            return false;
        } finally {
            if (event != null) {
                event.recycle();
            }
        }
    }

    @Override
    public void destroy() {
        Log.i(TAG, "destroy, exiting");
        System.exit(0);
    }

    private static MotionEvent buildScrollEvent(int x, int y, float vScroll, int displayId) {
        long now = SystemClock.uptimeMillis();

        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[1];
        props[0] = new MotionEvent.PointerProperties();
        props[0].id = 0;
        props[0].toolType = MotionEvent.TOOL_TYPE_MOUSE;

        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[1];
        coords[0] = new MotionEvent.PointerCoords();
        coords[0].x = x;
        coords[0].y = y;
        coords[0].pressure = 1f;
        coords[0].size = 1f;
        coords[0].setAxisValue(MotionEvent.AXIS_VSCROLL, vScroll);

        if (Build.VERSION.SDK_INT >= 29) {
            return MotionEvent.obtain(now, now, MotionEvent.ACTION_SCROLL, 1, props, coords,
                    0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, displayId);
        }
        // Android 9 及以下没有带 displayId 的公开重载，走反射调用隐藏版本
        try {
            Method m = MotionEvent.class.getMethod("obtain", long.class, long.class, int.class,
                    int.class, MotionEvent.PointerProperties[].class, MotionEvent.PointerCoords[].class,
                    int.class, int.class, float.class, float.class, int.class, int.class, int.class);
            return (MotionEvent) m.invoke(null, now, now, MotionEvent.ACTION_SCROLL, 1, props, coords,
                    0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE);
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean inject(InputEvent event) throws Exception {
        if (sInject == null) {
            Object manager;
            try {
                // Android 12+ 的主入口
                Class<?> clazz = Class.forName("android.hardware.input.InputManagerGlobal");
                manager = clazz.getMethod("getInstance").invoke(null);
            } catch (Throwable t) {
                // 老系统回退
                Class<?> clazz = Class.forName("android.hardware.input.InputManager");
                manager = clazz.getMethod("getInstance").invoke(null);
            }
            sManager = manager;
            sInject = manager.getClass().getMethod("injectInputEvent", InputEvent.class, int.class);
        }
        // 0 = INJECT_INPUT_EVENT_MODE_ASYNC，与 scrcpy 一致
        Object result = sInject.invoke(sManager, event, 0);
        return result instanceof Boolean && (Boolean) result;
    }
}
