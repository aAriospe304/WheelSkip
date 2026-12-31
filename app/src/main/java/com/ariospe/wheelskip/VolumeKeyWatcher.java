package com.ariospe.wheelskip;

import java.io.BufferedReader;
import java.io.InputStreamReader;

import com.ariospe.wheelskip.shizuku.ShizukuManager;

/**
 * 用 Shizuku 以 shell 身份跑 {@code getevent -l}，旁听音量键。
 * 解析输出行里的 KEY_VOLUMEDOWN / KEY_VOLUMEUP（只在 DOWN 时回调）。
 */
public final class VolumeKeyWatcher {
    public interface Listener {
        /** @param down true=音量下键，false=音量上键 */
        void onVolumeKey(boolean down);
    }

    private final Listener mListener;
    private Process mProcess;
    private volatile boolean mRunning;

    public VolumeKeyWatcher(Listener listener) {
        mListener = listener;
    }

    public boolean start() {
        try {
            Process p = ShizukuManager.newProcess(new String[]{"sh", "-c", "getevent -l"}, null, null);
            if (p == null) {
                return false;
            }
            mProcess = p;
            mRunning = true;
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        BufferedReader reader = new BufferedReader(
                                new InputStreamReader(mProcess.getInputStream()));
                        String line;
                        while (mRunning && (line = reader.readLine()) != null) {
                            String s = line.trim();
                            if (s.contains("KEY_VOLUMEDOWN") && s.endsWith("DOWN")) {
                                mListener.onVolumeKey(true);
                            } else if (s.contains("KEY_VOLUMEUP") && s.endsWith("DOWN")) {
                                mListener.onVolumeKey(false);
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }, "wheelskip-volkeys");
            t.setDaemon(true);
            t.start();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public void stop() {
        mRunning = false;
        try {
            if (mProcess != null) {
                mProcess.destroy();
            }
        } catch (Throwable ignored) {
        }
        mProcess = null;
    }
}
