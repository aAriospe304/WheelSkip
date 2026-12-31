package com.ariospe.wheelskip;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;

import com.ariospe.wheelskip.shizuku.IInputService;
import com.ariospe.wheelskip.shizuku.ShizukuManager;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 把「滚 N 次」翻译成 N 个系统级鼠标滚轮事件（ACTION_SCROLL + SOURCE_MOUSE），
 * 由 Shizuku UserService 以 shell 身份注入，与 scrcpy 的滚轮同构。
 *
 * <p>方向约定：{@code direction > 0} 表示向下滚（下一个视频），{@code direction < 0} 表示向上滚。
 */
public final class ScrollEngine {
    private static final String TAG = "WheelSkip.Engine";
    private static final float VSCROLL_STEP = 1f;

    private static ScrollEngine sInstance;

    private final Context mContext;
    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private volatile boolean mBusy;

    public interface Callback {
        void onDone(int done, int total, boolean ok);
    }

    private ScrollEngine(Context context) {
        mContext = context.getApplicationContext();
    }

    public static synchronized ScrollEngine get(Context context) {
        if (sInstance == null) {
            sInstance = new ScrollEngine(context);
        }
        return sInstance;
    }

    /** 任何入口（Activity / Service）都可以先调它，保证 Shizuku 监听器已注册并尝试绑定。 */
    public static void init(Context context) {
        ScrollEngine engine = get(context);
        ShizukuManager.init(engine.mContext);
        if (ShizukuManager.hasPermission()) {
            ShizukuManager.bind();
        }
    }

    public boolean isReady() {
        return ShizukuManager.isConnected();
    }

    public void fire(int direction, int count, int intervalMs, Callback callback) {
        fire(direction, count, intervalMs, false, callback);
    }

    public void fire(final int direction, final int count, final int intervalMs,
                     final boolean logEach, final Callback callback) {
        if (mBusy) {
            if (callback != null) {
                callback.onDone(0, count, false);
            }
            return;
        }
        final IInputService service = ShizukuManager.getService();
        if (service == null) {
            if (callback != null) {
                callback.onDone(0, count, false);
            }
            return;
        }
        mBusy = true;
        mExecutor.execute(new Runnable() {
            @Override
            public void run() {
                int done = 0;
                boolean anyOk = false;
                try {
                    final int[] point = injectPoint();
                    final boolean invert = Prefs.isInvert(mContext);
                    float vScroll = direction > 0 ? (invert ? VSCROLL_STEP : -VSCROLL_STEP)
                            : (invert ? -VSCROLL_STEP : VSCROLL_STEP);
                    for (int i = 0; i < count; i++) {
                        boolean ok = service.scroll(point[0], point[1], vScroll, 0);
                        if (ok) {
                            anyOk = true;
                            done++;
                        }
                        if (logEach) {
                            Log.i(TAG, "scroll #" + (i + 1) + " -> " + ok);
                        }
                        if (i < count - 1 && intervalMs > 0) {
                            Thread.sleep(intervalMs);
                        }
                    }
                } catch (Throwable t) {
                    Log.e(TAG, "wheel fire failed", t);
                } finally {
                    mBusy = false;
                }
                postResult(callback, done, count, anyOk);
            }
        });
    }

    private void postResult(final Callback callback, final int done, final int total, final boolean ok) {
        mMain.post(new Runnable() {
            @Override
            public void run() {
                if (callback != null) {
                    callback.onDone(done, total, ok);
                }
            }
        });
    }

    /** 屏幕中央；如果悬浮按钮正好压在中央附近，就上移避开。 */
    private int[] injectPoint() {
        DisplayMetrics dm = new DisplayMetrics();
        WindowManager wm = (WindowManager) mContext.getSystemService(Context.WINDOW_SERVICE);
        wm.getDefaultDisplay().getRealMetrics(dm);
        int cx = dm.widthPixels / 2;
        int cy = dm.heightPixels / 2;
        int bx = Prefs.getBtnX(mContext);
        int by = Prefs.getBtnY(mContext);
        if (bx >= 0 && by >= 0
                && Math.abs(cx - bx) < 240 && Math.abs(cy - by) < 240) {
            cy = dm.heightPixels / 4;
        }
        return new int[]{cx, cy};
    }
}
