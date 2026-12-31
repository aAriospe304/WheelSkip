package com.ariospe.wheelskip;

import android.content.Context;
import android.content.SharedPreferences;

/** 所有可调参数集中在这里，MainActivity 和后台服务共用。 */
public final class Prefs {
    private static final String NAME = "wheelskip";

    public static final String KEY_COUNT = "count";
    public static final String KEY_INTERVAL = "interval";
    public static final String KEY_VOLUME_KEYS = "volume_keys";
    public static final String KEY_OVERLAY = "overlay";
    public static final String KEY_INVERT = "invert";
    public static final String KEY_MODE = "mode";
    public static final String KEY_BTN_X = "btn_x";
    public static final String KEY_BTN_Y = "btn_y";

    public static final int DEFAULT_COUNT = 5;
    public static final int DEFAULT_INTERVAL = 100;

    private Prefs() {
    }

    public static SharedPreferences get(Context context) {
        return context.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static int getCount(Context context) {
        return clamp(get(context).getInt(KEY_COUNT, DEFAULT_COUNT), 1, 30);
    }

    public static int getInterval(Context context) {
        return clamp(get(context).getInt(KEY_INTERVAL, DEFAULT_INTERVAL), 0, 500);
    }

    public static boolean isVolumeKeysEnabled(Context context) {
        return get(context).getBoolean(KEY_VOLUME_KEYS, false);
    }

    public static boolean isOverlayEnabled(Context context) {
        return get(context).getBoolean(KEY_OVERLAY, false);
    }

    public static boolean isInvert(Context context) {
        return get(context).getBoolean(KEY_INVERT, false);
    }

    /** 0=自动(滚轮优先) 1=仅滚轮(Shizuku) 2=仅无障碍(免 Shizuku)。 */
    public static int getMode(Context context) {
        return clamp(get(context).getInt(KEY_MODE, AccessibilityScroller.MODE_AUTO), 0, 2);
    }

    public static void setMode(Context context, int mode) {
        get(context).edit().putInt(KEY_MODE, mode).apply();
    }

    public static int getBtnX(Context context) {
        return get(context).getInt(KEY_BTN_X, -1);
    }

    public static int getBtnY(Context context) {
        return get(context).getInt(KEY_BTN_Y, -1);
    }

    public static void setBtnPos(Context context, int x, int y) {
        get(context).edit().putInt(KEY_BTN_X, x).putInt(KEY_BTN_Y, y).apply();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
