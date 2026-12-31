package com.ariospe.wheelskip.shell;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;

/**
 * 由 Shizuku 以 shell 身份通过 app_process 拉起（uid 2000，持有 INJECT_EVENTS）。
 * 从 stdin 读命令，注入滚轮事件，stdout 回 OK / FAIL。
 *
 * <p>协议：{@code S <x> <y> <vscroll>} → OK/FAIL；{@code P} → PONG；{@code Q} → 退出。
 */
public final class InjectorMain {
    private static Object sManager;
    private static Method sInject;

    public static void main(String[] args) {
        exemptHiddenApi();
        System.out.println("READY uid=" + android.os.Process.myUid());
        System.out.flush();
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
        try {
            String line;
            while ((line = in.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) {
                    continue;
                }
                if ("Q".equals(line)) {
                    break;
                }
                if ("P".equals(line)) {
                    System.out.println("PONG");
                    System.out.flush();
                    continue;
                }
                String[] parts = line.split("\\s+");
                if (parts.length >= 4 && "S".equals(parts[0])) {
                    boolean ok = false;
                    try {
                        ok = scroll(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]),
                                Float.parseFloat(parts[3]));
                    } catch (Throwable ignored) {
                    }
                    System.out.println(ok ? "OK" : "FAIL");
                    System.out.flush();
                } else {
                    System.out.println("ERR");
                    System.out.flush();
                }
            }
        } catch (Throwable ignored) {
        }
        System.exit(0);
    }

    private static void exemptHiddenApi() {
        try {
            Class<?> vm = Class.forName("dalvik.system.VMRuntime");
            Object runtime = vm.getMethod("getRuntime").invoke(null);
            vm.getMethod("setHiddenApiExemptions", String[].class).invoke(runtime, (Object) new String[]{"L"});
        } catch (Throwable ignored) {
        }
    }

    private static boolean scroll(int x, int y, float vScroll) throws Exception {
        MotionEvent event = build(x, y, vScroll);
        if (event == null) {
            return false;
        }
        try {
            return inject(event);
        } finally {
            event.recycle();
        }
    }

    private static MotionEvent build(int x, int y, float vScroll) {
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

        if (android.os.Build.VERSION.SDK_INT >= 29) {
            return MotionEvent.obtain(now, now, MotionEvent.ACTION_SCROLL, 1, props, coords,
                    0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        }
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
                Class<?> clazz = Class.forName("android.hardware.input.InputManagerGlobal");
                manager = clazz.getMethod("getInstance").invoke(null);
            } catch (Throwable t) {
                Class<?> clazz = Class.forName("android.hardware.input.InputManager");
                manager = clazz.getMethod("getInstance").invoke(null);
            }
            sManager = manager;
            sInject = manager.getClass().getMethod("injectInputEvent", InputEvent.class, int.class);
        }
        Object result = sInject.invoke(sManager, event, 0);
        return result instanceof Boolean && (Boolean) result;
    }
}
