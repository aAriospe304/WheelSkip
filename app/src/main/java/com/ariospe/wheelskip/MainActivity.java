package com.ariospe.wheelskip;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.method.ScrollingMovementMethod;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.ariospe.wheelskip.shizuku.ShizukuManager;

public class MainActivity extends Activity implements ShizukuManager.StateListener {
    private static final int REQ_OVERLAY = 1001;
    private static final int REQ_NOTIFICATIONS = 1002;
    private static final long REFRESH_INTERVAL_MS = 2000;

    private TextView tvShizuku;
    private TextView tvOverlay;
    private TextView tvA11y;
    private TextView tvCountValue;
    private TextView tvIntervalValue;
    private TextView tvLog;
    private Switch swOverlay;
    private Switch swInvert;
    private Switch swVolume;
    private SeekBar sbCount;
    private SeekBar sbInterval;
    private SharedPreferences prefs;
    private boolean syncing;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mRefreshRunnable = new Runnable() {
        @Override
        public void run() {
            refreshStatus();
            mHandler.postDelayed(this, REFRESH_INTERVAL_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = Prefs.get(this);
        ShizukuManager.init(getApplicationContext());
        ShizukuManager.setStateListener(this);
        ScrollEngine.init(getApplicationContext());

        setContentView(buildUi());
        bindPrefs();
        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        syncSwitches();
        refreshStatus();
        mHandler.postDelayed(mRefreshRunnable, REFRESH_INTERVAL_MS);
    }

    @Override
    protected void onPause() {
        mHandler.removeCallbacks(mRefreshRunnable);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        mHandler.removeCallbacksAndMessages(null);
        ShizukuManager.setStateListener(null);
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_OVERLAY) {
            refreshStatus();
        }
    }

    // ------------------------------------------------------------ UI

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        root.setPadding(p, p, p, dp(32));
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        title.setTextColor(getColor(R.color.accent));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("系统级鼠标滚轮注入 · 一个滚轮，划走广告");
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sub.setTextColor(getColor(R.color.text_muted));
        root.addView(sub);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(getColor(R.color.card_bg));
        bg.setCornerRadius(dp(12));
        card.setBackground(bg);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = dp(12);
        root.addView(card, cardLp);

        tvShizuku = statusLine();
        tvOverlay = statusLine();
        tvA11y = statusLine();
        card.addView(tvShizuku);
        card.addView(tvOverlay);
        card.addView(tvA11y);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams btnRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btnRowLp.topMargin = dp(10);

        Button btnShizuku = makeButton("① 授权 Shizuku", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onShizukuClicked();
            }
        });
        Button btnOverlay = makeButton("② 悬浮窗权限", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            }
        });
        Button btnA11y = makeButton("③ 无障碍设置", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        });
        buttons.addView(btnShizuku, weightLp());
        buttons.addView(btnOverlay, weightLp());
        buttons.addView(btnA11y, weightLp());
        root.addView(buttons, btnRowLp);

        root.addView(sectionTitle("参数"));

        tvCountValue = valueText();
        sbCount = new SeekBar(this);
        sbCount.setMax(29);
        root.addView(labeledSeek("每次滚动次数", tvCountValue, sbCount));

        tvIntervalValue = valueText();
        sbInterval = new SeekBar(this);
        sbInterval.setMax(50);
        root.addView(labeledSeek("滚动间隔（每次之间）", tvIntervalValue, sbInterval));

        Button btnReset = makeButton("恢复默认（15 次 / 10 ms）", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.edit().putInt(Prefs.KEY_COUNT, Prefs.DEFAULT_COUNT)
                        .putInt(Prefs.KEY_INTERVAL, Prefs.DEFAULT_INTERVAL).apply();
                sbCount.setProgress(Prefs.DEFAULT_COUNT - 1);
                sbInterval.setProgress(Prefs.DEFAULT_INTERVAL / 10);
                log("已恢复默认：15 次 / 10 ms");
            }
        });
        root.addView(btnReset);

        swInvert = new Switch(this);
        swInvert.setText("方向反转（滚反了就打开）");
        swInvert.setTextColor(0xFFFFFFFF);
        swInvert.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        swInvert.setPadding(0, dp(10), 0, dp(4));
        root.addView(swInvert);

        root.addView(sectionTitle("触发方式"));

        swOverlay = new Switch(this);
        swOverlay.setText("悬浮按钮（单击 ↓，长按 ↑，可拖动）");
        swOverlay.setTextColor(0xFFFFFFFF);
        swOverlay.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        root.addView(swOverlay);

        swVolume = new Switch(this);
        swVolume.setText("音量键接管（音量下 ↓，音量上 ↑，需开启无障碍）");
        swVolume.setTextColor(0xFFFFFFFF);
        swVolume.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        root.addView(swVolume);

        root.addView(sectionTitle("测试"));

        LinearLayout testRow = new LinearLayout(this);
        testRow.setOrientation(LinearLayout.HORIZONTAL);
        Button btnDown = makeButton("↓ 向下滚 N 次", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                test(1);
            }
        });
        Button btnUp = makeButton("↑ 向上滚 N 次", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                test(-1);
            }
        });
        testRow.addView(btnDown, weightLp());
        testRow.addView(btnUp, weightLp());
        LinearLayout.LayoutParams testLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        testLp.topMargin = dp(6);
        root.addView(testRow, testLp);

        tvLog = new TextView(this);
        tvLog.setTypeface(Typeface.MONOSPACE);
        tvLog.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvLog.setTextColor(getColor(R.color.text_muted));
        tvLog.setBackgroundColor(getColor(R.color.log_bg));
        tvLog.setPadding(dp(8), dp(8), dp(8), dp(8));
        tvLog.setMaxLines(12);
        tvLog.setMovementMethod(new ScrollingMovementMethod());
        LinearLayout.LayoutParams logLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        logLp.topMargin = dp(10);
        root.addView(tvLog, logLp);

        TextView tip = new TextView(this);
        tip.setText("原理：注入 ACTION_SCROLL + SOURCE_MOUSE 的系统级鼠标滚轮事件（与 scrcpy 同构），"
                + "走 onGenericMotionEvent，不进入触摸分发链，广告层的触摸拦截收不到。");
        tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tip.setTextColor(getColor(R.color.text_hint));
        LinearLayout.LayoutParams tipLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tipLp.topMargin = dp(16);
        root.addView(tip, tipLp);

        return scroll;
    }

    private TextView statusLine() {
        TextView tv = new TextView(this);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setTextColor(0xFFE5E7EB);
        tv.setPadding(0, dp(3), 0, dp(3));
        return tv;
    }

    private TextView valueText() {
        TextView tv = new TextView(this);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setTextColor(getColor(R.color.accent));
        return tv;
    }

    private TextView sectionTitle(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setTextColor(getColor(R.color.text_hint));
        tv.setPadding(0, dp(18), 0, dp(6));
        return tv;
    }

    private Button makeButton(String label, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setOnClickListener(listener);
        return b;
    }

    private LinearLayout.LayoutParams weightLp() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private View labeledSeek(String label, TextView valueView, SeekBar bar) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        row.addView(t, weightLp());
        row.addView(valueView);
        col.addView(row);
        col.addView(bar);
        return col;
    }

    private void bindPrefs() {
        syncing = true;

        sbCount.setProgress(Prefs.getCount(this) - 1);
        tvCountValue.setText(Prefs.getCount(this) + " 次");
        sbCount.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int count = progress + 1;
                tvCountValue.setText(count + " 次");
                prefs.edit().putInt(Prefs.KEY_COUNT, count).apply();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });

        sbInterval.setProgress(Prefs.getInterval(this) / 10);
        tvIntervalValue.setText(Prefs.getInterval(this) + " ms");
        sbInterval.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int ms = progress * 10;
                tvIntervalValue.setText(ms + " ms");
                prefs.edit().putInt(Prefs.KEY_INTERVAL, ms).apply();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });

        swInvert.setChecked(Prefs.isInvert(this));
        swInvert.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                if (syncing) {
                    return;
                }
                prefs.edit().putBoolean(Prefs.KEY_INVERT, isChecked).apply();
                log("方向反转 = " + isChecked);
            }
        });

        swOverlay.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                if (syncing) {
                    return;
                }
                onOverlayToggle(isChecked);
            }
        });

        swVolume.setChecked(Prefs.isVolumeKeysEnabled(this));
        swVolume.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                if (syncing) {
                    return;
                }
                onVolumeToggle(isChecked);
            }
        });

        syncing = false;
    }

    private void syncSwitches() {
        syncing = true;
        swInvert.setChecked(Prefs.isInvert(this));
        swOverlay.setChecked(Prefs.isOverlayEnabled(this));
        swVolume.setChecked(Prefs.isVolumeKeysEnabled(this));
        syncing = false;
    }

    // ------------------------------------------------------------ 动作

    private void onShizukuClicked() {
        if (!ShizukuManager.isInstalled()) {
            toast("未检测到 Shizuku：请先安装并启动 Shizuku 服务");
            return;
        }
        if (ShizukuManager.hasPermission()) {
            ShizukuManager.connect();
            toast("已授权，正在启动注入进程…");
        } else {
            ShizukuManager.requestPermission();
            toast("请在 Shizuku 弹窗里点「允许」");
        }
        refreshStatus();
    }

    private void onOverlayToggle(boolean on) {
        if (on) {
            if (!Settings.canDrawOverlays(this)) {
                swOverlay.setChecked(false);
                toast("请先授予「显示在其他应用上层」权限");
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
                return;
            }
            if (Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
            }
            prefs.edit().putBoolean(Prefs.KEY_OVERLAY, true).apply();
            startForegroundService(new Intent(this, OverlayService.class));
            log("悬浮按钮：开");
        } else {
            prefs.edit().putBoolean(Prefs.KEY_OVERLAY, false).apply();
            stopService(new Intent(this, OverlayService.class));
            log("悬浮按钮：关");
        }
        refreshStatus();
    }

    private void onVolumeToggle(boolean on) {
        if (on && !ShizukuManager.isConnected()) {
            swVolume.setChecked(false);
            toast("请先让 Shizuku 注入进程连接成功");
            return;
        }
        if (on && !isAccessibilityEnabled()) {
            swVolume.setChecked(false);
            toast("请先开启无障碍服务「WheelSkip 音量键滚轮」");
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            return;
        }
        prefs.edit().putBoolean(Prefs.KEY_VOLUME_KEYS, on).apply();
        log("音量键接管：" + (on ? "开" : "关"));
        refreshStatus();
    }

    private void test(final int direction) {
        if (!ScrollEngine.get(this).isReady()) {
            toast("Shizuku 注入服务未连接：先点「① 授权 Shizuku」");
            return;
        }
        final int count = Prefs.getCount(this);
        final int interval = Prefs.getInterval(this);
        log("测试 " + (direction > 0 ? "↓" : "↑") + " × " + count + " @ " + interval + "ms");
        ScrollEngine.get(this).fire(direction, count, interval, true, new ScrollEngine.Callback() {
            @Override
            public void onDone(int done, int total, boolean ok) {
                log("结果：" + done + "/" + total + (ok ? " 注入成功" : " 注入失败"));
            }
        });
    }

    private void refreshStatus() {
        if (tvShizuku == null) {
            return;
        }
        String shizukuText;
        int shizukuColor;
        int version = ShizukuManager.serverVersion();
        if (!ShizukuManager.isInstalled()) {
            shizukuText = "● Shizuku：未检测到（请安装并启动 Shizuku）";
            shizukuColor = 0xFFF59E0B;
        } else if (!ShizukuManager.hasPermission()) {
            shizukuText = "● Shizuku：已检测到（API " + version + "），未授权 → 点「① 授权 Shizuku」";
            shizukuColor = 0xFFF59E0B;
        } else if (ShizukuManager.isConnected()) {
            int uid = ShizukuManager.uid();
            shizukuText = "● Shizuku：已连接 · 注入服务 uid=" + uid
                    + (uid == 2000 ? "（shell ✓）" : "（非 shell，可能无法注入）");
            shizukuColor = 0xFF34D399;
        } else {
            String err = ShizukuManager.lastError();
            shizukuText = "● Shizuku：已授权（API " + version + "，服务端 uid="
                    + ShizukuManager.serverUid() + "），正在启动注入进程…"
                    + (err.isEmpty() ? "" : "\n   上次错误：" + err);
            shizukuColor = getColor(R.color.accent);
            ShizukuManager.connect();
        }
        tvShizuku.setText(shizukuText);
        tvShizuku.setTextColor(shizukuColor);

        tvOverlay.setText("● 悬浮窗权限：" + (Settings.canDrawOverlays(this) ? "已授权" : "未授权"));
        tvOverlay.setTextColor(Settings.canDrawOverlays(this) ? 0xFF34D399 : 0xFFF59E0B);

        tvA11y.setText("● 无障碍服务：" + (isAccessibilityEnabled() ? "已开启" : "未开启"));
        tvA11y.setTextColor(isAccessibilityEnabled() ? 0xFF34D399 : 0xFFF59E0B);
    }

    private boolean isAccessibilityEnabled() {
        String enabled = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) {
            return false;
        }
        for (String item : enabled.split(":")) {
            if (item.toLowerCase().startsWith(getPackageName().toLowerCase() + "/")) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void onStateChanged() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                refreshStatus();
            }
        });
    }

    private void log(String line) {
        if (tvLog == null) {
            return;
        }
        String ts = android.text.format.DateFormat.format("HH:mm:ss", System.currentTimeMillis()).toString();
        tvLog.append("[" + ts + "] " + line + "\n");
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
