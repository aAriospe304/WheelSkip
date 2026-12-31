package com.ariospe.wheelskip;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 悬浮按钮：单击 = 向下滚 N 次（跳过广告/下一个），长按 = 向上滚 N 次（上一个），可拖动。
 */
public class OverlayService extends Service {
    private static final String CHANNEL_ID = "wheelskip";
    private static final int NOTIFICATION_ID = 0x51;

    private WindowManager mWindowManager;
    private TextView mButton;
    private WindowManager.LayoutParams mLp;
    private SharedPreferences mPrefs;
    private SharedPreferences.OnSharedPreferenceChangeListener mPrefListener;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private float mDownRawX;
    private float mDownRawY;
    private int mStartX;
    private int mStartY;
    private boolean mMoved;
    private boolean mLongPressed;

    private final Runnable mLongPressRunnable = new Runnable() {
        @Override
        public void run() {
            if (!mMoved) {
                mLongPressed = true;
                trigger(-1);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        ScrollEngine.init(this);
        mPrefs = Prefs.get(this);
        mWindowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        startForeground(NOTIFICATION_ID, buildNotification());
        if (!Settings.canDrawOverlays(this)) {
            stopSelf();
            return;
        }
        addButton();
        mPrefListener = new SharedPreferences.OnSharedPreferenceChangeListener() {
            @Override
            public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
                if (Prefs.KEY_COUNT.equals(key)) {
                    updateButtonText();
                }
            }
        };
        mPrefs.registerOnSharedPreferenceChangeListener(mPrefListener);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        mHandler.removeCallbacksAndMessages(null);
        if (mPrefListener != null && mPrefs != null) {
            mPrefs.unregisterOnSharedPreferenceChangeListener(mPrefListener);
        }
        if (mButton != null && mWindowManager != null) {
            try {
                mWindowManager.removeView(mButton);
            } catch (Throwable ignored) {
            }
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private Notification buildNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "WheelSkip",
                    NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }
        PendingIntent contentIntent = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_wheel)
                .setContentTitle("WheelSkip 运行中")
                .setContentText("单击悬浮球向下滚，长按向上滚")
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .build();
    }

    private void addButton() {
        int size = dp(60);
        mButton = new TextView(this);
        mButton.setBackgroundResource(R.drawable.overlay_button_bg);
        mButton.setGravity(Gravity.CENTER);
        mButton.setTextColor(0xFFFFFFFF);
        mButton.setTextSize(14);
        mButton.setAlpha(0.92f);
        updateButtonText();

        mLp = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        mLp.gravity = Gravity.TOP | Gravity.START;

        DisplayMetrics dm = new DisplayMetrics();
        mWindowManager.getDefaultDisplay().getRealMetrics(dm);
        int savedX = Prefs.getBtnX(this);
        int savedY = Prefs.getBtnY(this);
        if (savedX >= 0 && savedY >= 0) {
            mLp.x = savedX;
            mLp.y = savedY;
        } else {
            mLp.x = dm.widthPixels - size - dp(8);
            mLp.y = dm.heightPixels / 2 - size / 2;
        }

        mButton.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                return handleTouch(event);
            }
        });
        mWindowManager.addView(mButton, mLp);
    }

    private boolean handleTouch(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mMoved = false;
                mLongPressed = false;
                mDownRawX = event.getRawX();
                mDownRawY = event.getRawY();
                mStartX = mLp.x;
                mStartY = mLp.y;
                mHandler.postDelayed(mLongPressRunnable, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = event.getRawX() - mDownRawX;
                float dy = event.getRawY() - mDownRawY;
                int slop = ViewConfiguration.get(this).getScaledTouchSlop();
                if (!mMoved && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                    mMoved = true;
                    mHandler.removeCallbacks(mLongPressRunnable);
                }
                if (mMoved) {
                    mLp.x = mStartX + (int) dx;
                    mLp.y = mStartY + (int) dy;
                    mWindowManager.updateViewLayout(mButton, mLp);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                mHandler.removeCallbacks(mLongPressRunnable);
                if (mMoved) {
                    Prefs.setBtnPos(this, mLp.x, mLp.y);
                } else if (!mLongPressed) {
                    trigger(1);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                mHandler.removeCallbacks(mLongPressRunnable);
                return true;
            default:
                return false;
        }
    }

    private void updateButtonText() {
        if (mButton != null) {
            mButton.setText("↓" + Prefs.getCount(this));
        }
    }

    private void trigger(int direction) {
        int count = Prefs.getCount(this);
        int interval = Prefs.getInterval(this);
        if (!ScrollEngine.get(this).isReady()) {
            Toast.makeText(this, "Shizuku 注入服务未连接：请先在 App 里授权 Shizuku", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, (direction > 0 ? "↓ " : "↑ ") + count + " 次", Toast.LENGTH_SHORT).show();
        ScrollEngine.get(this).fire(direction, count, interval, null);
    }

    private int dp(int value) {
        Resources r = getResources();
        return (int) (value * r.getDisplayMetrics().density + 0.5f);
    }
}
