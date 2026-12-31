package com.ariospe.wheelskip;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.graphics.Path;
import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayDeque;
import java.util.List;

/**
 * 免 Shizuku 的无障碍滚动：
 *  1) 节点滚动：找屏幕中央的可滚动节点，直接 performAction(ACTION_SCROLL_FORWARD/BACKWARD)，
 *     不产生触摸事件，不经过触摸分发链；
 *  2) 手势滑动：节点滚动无效时，用 dispatchGesture 注入上/下滑动。
 */
public final class AccessibilityScroller {
    public static final int MODE_AUTO = 0;
    public static final int MODE_WHEEL = 1;
    public static final int MODE_A11Y = 2;

    private AccessibilityScroller() {
    }

    public static int scrollNodes(AccessibilityService service, int direction, int count, int intervalMs) {
        int done = 0;
        for (int i = 0; i < count; i++) {
            if (performNodeOnce(service, direction)) {
                done++;
            }
            sleep(intervalMs);
        }
        return done;
    }

    public static int scrollGestures(AccessibilityService service, int direction, int count, int intervalMs) {
        int done = 0;
        DisplayMetrics dm = displayMetrics(service);
        float cx = dm.widthPixels / 2f;
        float cy = dm.heightPixels / 2f;
        float dy = dm.heightPixels * 0.22f;
        float fromY = direction > 0 ? cy + dy : cy - dy;
        float toY = direction > 0 ? cy - dy : cy + dy;
        for (int i = 0; i < count; i++) {
            Path path = new Path();
            path.moveTo(cx, fromY);
            path.lineTo(cx, toY);
            GestureDescription gesture = new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(path, 0, 200))
                    .build();
            if (service.dispatchGesture(gesture, null, null)) {
                done++;
            }
            sleep(intervalMs);
        }
        return done;
    }

    private static boolean performNodeOnce(AccessibilityService service, int direction) {
        AccessibilityNodeInfo root;
        try {
            root = service.getRootInActiveWindow();
        } catch (Throwable t) {
            return false;
        }
        if (root == null) {
            return false;
        }
        DisplayMetrics dm = displayMetrics(service);
        AccessibilityNodeInfo target = findScrollable(root, direction,
                dm.widthPixels / 2, dm.heightPixels / 2);
        if (target == null) {
            return false;
        }
        int action = direction > 0
                ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
        return target.performAction(action);
    }

    private static DisplayMetrics displayMetrics(Context context) {
        DisplayMetrics dm = new DisplayMetrics();
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        if (wm != null) {
            wm.getDefaultDisplay().getRealMetrics(dm);
        }
        return dm;
    }

    /** 广度优先：优先返回屏幕中央、可滚动、且支持对应滚动方向的节点。 */
    private static AccessibilityNodeInfo findScrollable(AccessibilityNodeInfo root, int direction,
                                                        int centerX, int centerY) {
        AccessibilityNodeInfo first = null;
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            AccessibilityNodeInfo node = queue.poll();
            if (node == null) {
                continue;
            }
            boolean scrollable = node.isScrollable() && supportsScroll(node, direction);
            if (scrollable) {
                Rect bounds = new Rect();
                node.getBoundsInScreen(bounds);
                if (bounds.contains(centerX, centerY)) {
                    return node;
                }
                if (first == null) {
                    first = node;
                }
            }
            int childCount = node.getChildCount();
            for (int i = 0; i < childCount; i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) {
                    queue.add(child);
                }
            }
        }
        return first;
    }

    private static boolean supportsScroll(AccessibilityNodeInfo node, int direction) {
        int action = direction > 0
                ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
        try {
            List<AccessibilityNodeInfo.AccessibilityAction> actions = node.getActionList();
            for (AccessibilityNodeInfo.AccessibilityAction a : actions) {
                if (a.getId() == action) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static void sleep(int ms) {
        if (ms <= 0) {
            return;
        }
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }
}
