package com.ariospe.wheelskip.shizuku;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * 客户端：通过 Shizuku.newProcess（反射调用私有 API）以 shell 身份起一个 app_process，
 * 运行本 APK 里的 {@code com.ariospe.wheelskip.shell.InjectorMain}，
 * 用 stdin/stdout 收发滚轮注入命令。
 *
 * <p>这条路径不依赖 Shizuku 的 UserService 机制（在部分机型上一直连不上）。
 */
public final class ShellInjector {
    private static final String TAG = "WheelSkip.ShellClient";
    private static final String MAIN_CLASS = "com.ariospe.wheelskip.shell.InjectorMain";
    private static final long START_TIMEOUT_MS = 8000;
    private static final long REPLY_TIMEOUT_MS = 1200;

    private Process mProcess;
    private OutputStream mOut;
    private final BlockingQueue<String> mLines = new LinkedBlockingQueue<>();
    private volatile boolean mAlive;
    private String mError = "";
    private int mRemoteUid = -1;

    public boolean start(Context context) {
        try {
            String apk = context.getPackageManager()
                    .getApplicationInfo(context.getPackageName(), 0).sourceDir;
            String cmd = "CLASSPATH='" + apk + "' /system/bin/app_process /system/bin"
                    + " --nice-name=wheelskip " + MAIN_CLASS;
            Log.i(TAG, "starting: " + cmd);
            Process p = ShizukuManager.newProcess(new String[]{"sh", "-c", cmd}, null, null);
            if (p == null) {
                mError = "Shizuku.newProcess 返回 null";
                return false;
            }
            mProcess = p;
            mOut = p.getOutputStream();
            final InputStream in = p.getInputStream();
            Thread reader = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        BufferedReader r = new BufferedReader(new InputStreamReader(in));
                        String line;
                        while ((line = r.readLine()) != null) {
                            mLines.offer(line);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }, "wheelskip-reader");
            reader.setDaemon(true);
            reader.start();

            long deadline = System.currentTimeMillis() + START_TIMEOUT_MS;
            while (System.currentTimeMillis() < deadline) {
                String line = mLines.poll(200, TimeUnit.MILLISECONDS);
                if (line == null) {
                    continue;
                }
                if (line.startsWith("READY")) {
                    mAlive = true;
                    try {
                        mRemoteUid = Integer.parseInt(line.substring(line.indexOf("uid=") + 4).trim());
                    } catch (Throwable ignored) {
                    }
                    return true;
                }
                Log.i(TAG, "ignored line: " + line);
            }
            mError = "注入进程未就绪（等待 READY 超时）";
            destroy();
            return false;
        } catch (Throwable t) {
            mError = t.getClass().getSimpleName() + ": " + t.getMessage();
            Log.e(TAG, "start failed", t);
            return false;
        }
    }

    public boolean inject(int x, int y, float vScroll) {
        if (!mAlive || mOut == null) {
            return false;
        }
        try {
            mOut.write(("S " + x + " " + y + " " + vScroll + "\n").getBytes("US-ASCII"));
            mOut.flush();
            long deadline = System.currentTimeMillis() + REPLY_TIMEOUT_MS;
            while (System.currentTimeMillis() < deadline) {
                String reply = mLines.poll(100, TimeUnit.MILLISECONDS);
                if (reply == null) {
                    continue;
                }
                if (reply.startsWith("OK")) {
                    return true;
                }
                if (reply.startsWith("FAIL") || reply.startsWith("ERR")) {
                    return false;
                }
            }
            return false;
        } catch (Throwable t) {
            mError = t.getClass().getSimpleName() + ": " + t.getMessage();
            return false;
        }
    }

    public boolean isAlive() {
        return mAlive && mProcess != null;
    }

    public int remoteUid() {
        return mRemoteUid;
    }

    public String error() {
        return mError;
    }

    public void destroy() {
        mAlive = false;
        try {
            if (mOut != null) {
                mOut.write("Q\n".getBytes("US-ASCII"));
                mOut.flush();
            }
        } catch (Throwable ignored) {
        }
        try {
            if (mProcess != null) {
                mProcess.destroy();
            }
        } catch (Throwable ignored) {
        }
        mProcess = null;
        mOut = null;
    }
}
