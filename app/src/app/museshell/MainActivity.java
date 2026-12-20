package app.museshell;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Muse 壳控制台（0.5.1 美化版）
 * 深色 + 绿色光晕主题，四步清单：1 填地址令牌 → 2 授权 → 3 启动服务 → 4 测试连接。
 * 每步完成自动打勾，全部完成顶部显示「全部就绪」。
 */
public class MainActivity extends Activity {

    // ---------- 配色 ----------
    private static final int BG = 0xFF0E1512;        // 深绿黑底
    private static final int CARD = 0xFF1A2620;      // 卡片
    private static final int CARD_EDGE = 0xFF2A3D33;
    private static final int ACCENT = 0xFF00E676;    // 绿色光晕同款
    private static final int ACCENT_DARK = 0xFF06351F;
    private static final int TEXT = 0xFFF2F7F4;
    private static final int MUTED = 0xFF9DB4A8;
    private static final int WARN = 0xFFFFC857;
    private static final int INPUT_BG = 0xFF101B16;

    private TextView heroStatus;
    private TextView actionStatus;
    private TextView logView;
    private EditText urlEdit;
    private EditText tokenEdit;

    // 每步的圆圈徽标 + 状态文字，refresh() 时更新打勾
    private final TextView[] stepBadge = new TextView[4];
    private final TextView[] stepState = new TextView[4];
    // 第 2 步四个授权子项
    private final TextView[] permState = new TextView[5];
    private TextView serviceState;
    private TextView testState;
    private CheckBox killBox;
    private final android.os.Handler ticker = new android.os.Handler(android.os.Looper.getMainLooper());
    private int tick = 0;
    private boolean userActionMsg = false;
    private final Runnable refreshRun = new Runnable() {
        @Override public void run() { refresh(); }
    };
    private final Runnable tickRun = new Runnable() {
        @Override public void run() { tick++; refreshConn(); ticker.postDelayed(this, 500); }
    };

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ledger.init(this);
        if (getWindow() != null) {
            getWindow().setStatusBarColor(BG);
            getWindow().setNavigationBarColor(BG);
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(18), dp(20), dp(18), dp(28));

        root.addView(buildHero());
        root.addView(buildActionRow());
        root.addView(buildStep1());
        root.addView(buildStep2());
        root.addView(buildStep3());
        root.addView(buildStep4());
        root.addView(buildSafetyCard());
        root.addView(buildLogCard());

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        scroll.addView(root);
        setContentView(scroll);

        urlEdit.setText(Prefs.baseUrl(this));
        tokenEdit.setText(Prefs.token(this));
        refresh();
        // 已配置好：打开自动连接（自动启动服务），急停开启时不自动
        if (Prefs.token(this).length() > 0
                && Prefs.baseUrl(this).indexOf("example.com") < 0
                && !Prefs.killSwitch(this)
                && !BridgeService.serviceRunning) {
            startBridge();
            BridgeService.connState = 1; refreshConn();
            refreshLater();
        } else if (BridgeService.serviceRunning) {
            refreshConn();
        }
    }

    // ================= 头部 =================
    private View buildHero() {
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(20), dp(20), dp(20), dp(18));
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0B3D24, 0xFF123B2A, 0xFF0E1512});
        g.setCornerRadius(dp(20));
        g.setStroke(dp(1), 0xFF1F6B45);
        hero.setBackground(g);

        TextView title = text("Muse 壳", 26, TEXT, true);
        hero.addView(title);
        TextView sub = text("让你的 Muse 安全地操作这台手机 · 操作时屏幕四周亮绿色光晕", 13, MUTED, false);
        sub.setPadding(0, dp(6), 0, 0);
        hero.addView(sub);

        heroStatus = text("", 14, ACCENT, true);
        heroStatus.setPadding(0, dp(14), 0, 0);
        hero.addView(heroStatus);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(16);
        hero.setLayoutParams(lp);
        return hero;
    }

    // ================= 第 1 步：填地址令牌 =================
    private View buildStep1() {
        LinearLayout card = card();
        card.addView(stepHeader(0, "第 1 步 · 填地址和令牌"));
        card.addView(desc("向你的 Muse 索取服务地址和配对令牌，粘贴到下面两行，再点保存。"));
        urlEdit = input("服务地址，如 https://xxxx.example.com", false);
        card.addView(urlEdit);
        tokenEdit = input("配对令牌（向你的 Muse 索取）", true);
        card.addView(tokenEdit);
        card.addView(primaryBtn("保存配对", new View.OnClickListener() {
            @Override public void onClick(View v) {
                String url = urlEdit.getText().toString().trim();
                String token = tokenEdit.getText().toString().trim();
                if (url.length() == 0 || token.length() == 0) {
                    toast("地址和令牌都要填");
                    return;
                }
                boolean changed = !url.equals(Prefs.baseUrl(MainActivity.this))
                        || !token.equals(Prefs.token(MainActivity.this));
                Prefs.sp(MainActivity.this).edit()
                        .putString("base_url", url)
                        .putString("token", token)
                        .apply();
                if (changed) {
                    // 地址/令牌变了，旧的测试结果作废，第 4 步重新测
                    Prefs.sp(MainActivity.this).edit().putBoolean("last_test_ok", false).apply();
                }
                toast("已保存，继续第 2 步授权");
                refresh();
            }
        }));
        return card;
    }

    // ================= 第 2 步：授权 =================
    private View buildStep2() {
        LinearLayout card = card();
        card.addView(stepHeader(1, "第 2 步 · 逐项授权"));
        card.addView(desc("四项都要开。点右边按钮去授权，回来会自动打勾。"));
        card.addView(permRow(0, "Shizuku 授权", "让 Muse 能点击、滑动、打开应用",
                "去授权", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        boolean sent = ShizukuPrivilege.request();
                        toast(sent ? "已发送请求，请在 Shizuku 弹窗里点允许"
                                : "Shizuku 未运行：先打开 Shizuku 并启动它的服务");
                        refreshLater();
                    }
                }));
        card.addView(permRow(1, "无障碍", "让 Muse 能看清屏幕内容",
                "去开启", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                        toast("找到「Muse 壳」并打开开关");
                    }
                }));
        card.addView(permRow(2, "悬浮窗", "显示操作时的绿色光晕",
                "去授权", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (Build.VERSION.SDK_INT >= 23) {
                            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:" + getPackageName())));
                        }
                    }
                }));
        card.addView(permRow(3, "文件权限", "让 Muse 能读写你指定的文件",
                "去授权", new View.OnClickListener() {
                    @Override public void onClick(View v) { askFilePerms(); refreshLater(); }
                }));
        card.addView(permRow(4, "电池白名单（建议）", "防止系统杀掉后台连接",
                "去设置", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (Build.VERSION.SDK_INT >= 23) {
                            try {
                                startActivity(new Intent(
                                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                        Uri.parse("package:" + getPackageName())));
                            } catch (Exception e) {
                                toast("这台手机不支持直接跳转，请到电池设置里手动允许");
                            }
                        }
                    }
                }));
        return card;
    }

    // ================= 第 3 步：启动服务 =================
    private View buildStep3() {
        LinearLayout card = card();
        card.addView(stepHeader(2, "第 3 步 · 启动服务"));
        card.addView(desc("启动后保持后台运行，Muse 才能连上这台手机。通知栏会显示连接状态。"));
        serviceState = text("", 14, MUTED, false);
        serviceState.setPadding(0, 0, 0, dp(10));
        card.addView(serviceState);
        return card;
    }

    // 第一步上面：状态提示条 + 启动 / 停止 / 测试 三个按钮并排
    // 提示显示在按钮上方，不再用底部弹窗（Toast），一眼能看到
    private View buildActionRow() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        actionStatus = text("点下面按钮，结果会显示在这里", 13, ACCENT, true);
        actionStatus.setGravity(Gravity.CENTER);
        actionStatus.setPadding(dp(14), dp(10), dp(14), dp(10));
        // 绿色光晕同款：深绿渐变底 + 翠绿描边 + 文字绿光晕
        GradientDrawable sg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0B3D24, 0xFF0E2A1C, 0xFF0E1512});
        sg.setCornerRadius(dp(12));
        sg.setStroke(dp(1), ACCENT);
        actionStatus.setShadowLayer(dp(6), 0, 0, 0xAA00E676);
        actionStatus.setBackground(sg);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = dp(10);
        actionStatus.setLayoutParams(slp);
        wrap.addView(actionStatus);

        LinearLayout row = hRow();
        row.addView(primaryBtnFlex("启动服务", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startBridge();
                BridgeService.connState = 1; userActionMsg = false; refreshConn();
                refreshLater();
            }
        }));
        Button stopBtn = ghostBtnFlex("停止服务", new View.OnClickListener() {
            @Override public void onClick(View v) {
                stopService(new Intent(MainActivity.this, BridgeService.class));
                BridgeService.connState = 0; userActionMsg = false; refreshConn();
                refreshLater();
            }
        });
        ((LinearLayout.LayoutParams) stopBtn.getLayoutParams()).rightMargin = dp(10);
        row.addView(stopBtn);
        row.addView(ghostBtnFlex("测试连接", new View.OnClickListener() {
            @Override public void onClick(View v) { runTest(); }
        }));
        wrap.addView(row);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(14);
        wrap.setLayoutParams(lp);
        return wrap;
    }

    private String lastActionText;
    private int lastActionColor;
    private void setActionStatus(String s, int color) {
        if (actionStatus == null) return;
        if (s.equals(lastActionText) && color == lastActionColor) return;
        lastActionText = s; lastActionColor = color;
        actionStatus.setText(s);
        actionStatus.setTextColor(color);
    }

    private static void setTextIfChanged(TextView tv, String s, int color) {
        if (tv == null) return;
        if (!s.contentEquals(tv.getText())) tv.setText(s);
        if (tv.getCurrentTextColor() != color) tv.setTextColor(color);
    }

    // ================= 第 4 步：测试 =================
    private View buildStep4() {
        LinearLayout card = card();
        card.addView(stepHeader(3, "第 4 步 · 测试连接"));
        card.addView(desc("测试按钮在第一步上面那一排，点「测试连接」验证地址和令牌。成功后就可以让 Muse 操作手机了。"));
        testState = text("", 14, MUTED, false);
        card.addView(testState);
        return card;
    }

    private void runTest() {
        final String base = Prefs.baseUrl(this);
        final String token = Prefs.token(this);
        if (token.length() == 0 || base.indexOf("example.com") >= 0) {
            setActionStatus("先完成第 1 步：填好地址和令牌并保存", WARN);
            return;
        }
        setActionStatus("测试连接中…", ACCENT);
        testState.setText("测试中…");
        testState.setTextColor(MUTED);
        new Thread(new Runnable() {
            @Override public void run() {
                String msg;
                boolean ok = false;
                try {
                    // POST /result 用假 id：只验证地址可达 + 令牌正确，不抢命令、无副作用
                    HttpUtil.Resp r = HttpUtil.request("POST", base + "/result", token,
                            Prefs.deviceId(MainActivity.this),
                            "{\"id\":\"ping-test\",\"result\":{\"ok\":true}}", 15000, 20000);
                    if (r.code == 200) {
                        ok = true;
                        msg = "连接成功，地址和令牌都对";
                    } else if (r.code == 401) {
                        msg = "令牌不对，回到第 1 步检查";
                    } else {
                        msg = "服务器返回 " + r.code + "，检查地址是否正确";
                    }
                } catch (Exception e) {
                    msg = "连不上：检查地址、网络，或隧道是否已过期";
                }
                final boolean okF = ok;
                final String msgF = msg;
                Prefs.sp(MainActivity.this).edit().putBoolean("last_test_ok", okF).apply();
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        userActionMsg = true; setActionStatus((okF ? "✓ " : "✗ ") + msgF, okF ? ACCENT : WARN);
                        refresh();
                    }
                });
            }
        }).start();
    }

    // ================= 安全开关 =================
    private View buildSafetyCard() {
        LinearLayout card = card();
        TextView h = text("安全开关", 17, TEXT, true);
        card.addView(h);
        card.addView(desc("支付、验证码、银行类操作永远不会自动执行。"));

        killBox = new CheckBox(this);
        killBox.setText("急停开关（开启后拒绝一切操作）");
        killBox.setTextColor(TEXT);
        killBox.setTextSize(14);
        killBox.setChecked(Prefs.killSwitch(this));
        killBox.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean checked) {
                Prefs.setKillSwitch(MainActivity.this, checked);
                toast(checked ? "急停已开启" : "急停已关闭");
                refresh();
            }
        });
        card.addView(killBox);

        CheckBox shellTrust = new CheckBox(this);
        shellTrust.setText("root shell 本次会话免审（服务重启后失效）");
        shellTrust.setTextColor(MUTED);
        shellTrust.setTextSize(13);
        shellTrust.setChecked(ToolDispatcher.shellTrustSession);
        shellTrust.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean checked) {
                ToolDispatcher.shellTrustSession = checked;
                toast(checked ? "shell 免审已开（本次会话）" : "shell 免审已关");
            }
        });
        card.addView(shellTrust);
        return card;
    }

    // ================= 日志 =================
    private View buildLogCard() {
        LinearLayout card = card();
        TextView h = text("状态与日志", 17, TEXT, true);
        card.addView(h);
        TextView dev = text("设备 ID：" + Prefs.deviceId(this), 12, MUTED, false);
        dev.setPadding(0, dp(6), 0, dp(10));
        card.addView(dev);
        LinearLayout row = hRow();
        row.addView(ghostBtnFlex("刷新", new View.OnClickListener() {
            @Override public void onClick(View v) { refresh(); }
        }));
        row.addView(ghostBtnFlex("清除日志", new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean any = Ledger.clear(MainActivity.this);
                toast(any ? "日志已清除" : "没有日志可清除");
                refresh();
            }
        }));
        card.addView(row);
        logView = text("", 11, MUTED, false);
        logView.setPadding(0, dp(12), 0, 0);
        card.addView(logView);
        return card;
    }

    // ================= 状态刷新 / 打勾 =================
    private void refreshLater() {
        // 授权弹窗/设置页返回需要一点时间，延迟再刷
        ticker.removeCallbacks(refreshRun);
        ticker.postDelayed(refreshRun, 800);
    }

    private void refresh() {
        try {
            refreshInner();
        } catch (Throwable t) {
            try {
                heroStatus.setText("状态读取出错（已拦截，不影响服务）");
                heroStatus.setTextColor(WARN);
            } catch (Throwable ignored) {
            }
        }
    }

    private void refreshInner() {
        boolean step1 = Prefs.token(this).length() > 0
                && Prefs.baseUrl(this).indexOf("example.com") < 0;

        boolean shizuku = ShizukuPrivilege.ready();
        boolean a11y = ShellA11yService.enabled();
        boolean overlay = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
        boolean files = filePermOk();
        boolean battery = batteryOk();
        boolean step2 = shizuku && a11y && overlay && files;

        boolean step3 = BridgeService.serviceRunning;
        boolean step4 = Prefs.sp(this).getBoolean("last_test_ok", false);

        setStep(0, step1, step1 ? "已保存" : "待填写");
        setStep(1, step2, step2 ? "四项齐了" : "还差 " + countMissing(shizuku, a11y, overlay, files) + " 项");
        setStep(2, step3 && BridgeService.connState == 2, !step3 ? "未启动" : BridgeService.connState == 2 ? "已连接" : "连接中");
        setStep(3, step4, step4 ? "已通过" : "待测试");

        setPerm(0, shizuku, "granted".equals(ShizukuPrivilege.state()) ? "已授权"
                : "denied".equals(ShizukuPrivilege.state()) ? "未授权" : "Shizuku 未运行");
        setPerm(1, a11y, a11y ? "已开启" : "未开启");
        setPerm(2, overlay, overlay ? "已授权" : "未授权");
        setPerm(3, files, files ? "已授权" : "未授权");
        setPerm(4, battery, battery ? "已允许" : "未设置");

        setTextIfChanged(serviceState, step3
                ? "● 服务运行中，等待 Muse 连接"
                : "○ 服务未启动，点顶部「启动服务」", step3 ? ACCENT : MUTED);
        setTextIfChanged(testState, step4 ? "● 上次测试成功" : "○ 还没测试通过",
                step4 ? ACCENT : MUTED);

        int done = (step1 ? 1 : 0) + (step2 ? 1 : 0) + (step3 ? 1 : 0) + (step4 ? 1 : 0);
        if (Prefs.killSwitch(this)) {
            heroStatus.setText("⛔ 急停已开启，一切操作被拒绝");
            heroStatus.setTextColor(WARN);
        } else if (done == 4) {
            heroStatus.setText("✓ 全部就绪，可以让 Muse 操作手机了");
            heroStatus.setTextColor(ACCENT);
        } else {
            heroStatus.setText("进度 " + done + " / 4 步，按顺序完成下面清单");
            heroStatus.setTextColor(MUTED);
        }

        if (killBox != null && killBox.isChecked() != Prefs.killSwitch(this)) {
            killBox.setChecked(Prefs.killSwitch(this));
        }
        String recent = Ledger.recent(this, 30);
        if (!recent.contentEquals(logView.getText())) logView.setText(recent);
    }

    private int countMissing(boolean... oks) {
        int n = 0;
        for (boolean ok : oks) if (!ok) n++;
        return n;
    }

    private boolean filePermOk() {
        if (Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager()) return true;
        return Build.VERSION.SDK_INT < 23
                || checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        == PackageManager.PERMISSION_GRANTED;
    }

    private boolean batteryOk() {
        if (Build.VERSION.SDK_INT < 23) return true;
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    private final boolean[] stepDoneCache = {false, false, false, false};
    private final boolean[] stepInit = new boolean[4];
    private void setStep(int i, boolean done, String state) {
        if (stepBadge[i] == null) return;
        if (!stepInit[i] || stepDoneCache[i] != done) {
            stepInit[i] = true; stepDoneCache[i] = done;
            stepBadge[i].setText(done ? "✓" : String.valueOf(i + 1));
            stepBadge[i].setTextColor(done ? ACCENT_DARK : TEXT);
            GradientDrawable g = (GradientDrawable) stepBadge[i].getBackground();
            if (g == null) {
                g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                stepBadge[i].setBackground(g);
            }
            g.setColor(done ? ACCENT : 0xFF2A3D33);
        }
        setTextIfChanged(stepState[i], state, done ? ACCENT : WARN);
    }

    private void setPerm(int i, boolean ok, String state) {
        setTextIfChanged(permState[i], (ok ? "✓ " : "○ ") + state, ok ? ACCENT : WARN);
    }

    // ================= 控件工厂 =================
    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(dp(18));
        g.setStroke(dp(1), CARD_EDGE);
        c.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(14);
        c.setLayoutParams(lp);
        return c;
    }

    private View stepHeader(int i, String title) {
        LinearLayout row = hRow();
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView badge = new TextView(this);
        badge.setText(String.valueOf(i + 1));
        badge.setTextSize(15);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setGravity(Gravity.CENTER);
        badge.setTextColor(TEXT);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0xFF2A3D33);
        badge.setBackground(g);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(30), dp(30));
        blp.rightMargin = dp(12);
        badge.setLayoutParams(blp);
        stepBadge[i] = badge;
        row.addView(badge);

        TextView t = text(title, 17, TEXT, true);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(t);

        TextView s = text("", 13, WARN, true);
        stepState[i] = s;
        row.addView(s);
        row.setPadding(0, 0, 0, dp(8));
        return row;
    }

    private View permRow(int i, String name, String why, String btnText, View.OnClickListener l) {
        LinearLayout row = hRow();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(text(name, 15, TEXT, true));
        col.addView(text(why, 12, MUTED, false));
        TextView st = text("", 12, WARN, false);
        st.setPadding(0, dp(3), 0, 0);
        permState[i] = st;
        col.addView(st);
        row.addView(col);

        Button b = ghostBtn(btnText, l);
        row.addView(b);
        return row;
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    private TextView desc(String s) {
        TextView t = text(s, 13, MUTED, false);
        t.setPadding(0, 0, 0, dp(12));
        return t;
    }

    private EditText input(String hint, boolean password) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(0xFF6E8578);
        e.setTextColor(TEXT);
        e.setTextSize(14);
        e.setSingleLine(true);
        if (password) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        } else {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        }
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(INPUT_BG);
        g.setCornerRadius(dp(12));
        g.setStroke(dp(1), CARD_EDGE);
        e.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        e.setLayoutParams(lp);
        return e;
    }

    private LinearLayout hRow() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        return r;
    }

    private Button baseBtn(String s, View.OnClickListener l, boolean primary) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(14);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        b.setTextColor(primary ? ACCENT_DARK : ACCENT);
        b.setPadding(dp(16), dp(10), dp(16), dp(10));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(12));
        if (primary) {
            g.setColor(ACCENT);
        } else {
            g.setColor(0xFF14231B);
            g.setStroke(dp(1), 0xFF1F6B45);
        }
        b.setBackground(g);
        b.setOnClickListener(l);
        return b;
    }

    private Button primaryBtn(String s, View.OnClickListener l) {
        Button b = baseBtn(s, l, true);
        b.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return b;
    }

    private Button ghostBtn(String s, View.OnClickListener l) {
        return baseBtn(s, l, false);
    }

    private Button primaryBtnFlex(String s, View.OnClickListener l) {
        Button b = baseBtn(s, l, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    private Button ghostBtnFlex(String s, View.OnClickListener l) {
        Button b = baseBtn(s, l, false);
        b.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return b;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void startBridge() {
        Intent svc = new Intent(this, BridgeService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc);
        else startService(svc);
    }

    private void askFilePerms() {
        if (Build.VERSION.SDK_INT >= 23) {
            requestPermissions(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE}, 7);
        }
        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                startActivity(i);
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
        }
    }

    private void refreshConn() {
        if (actionStatus == null) return;
        String dots = new String[]{"", ".", "..", "..."}[tick % 4];
        int st = BridgeService.serviceRunning ? BridgeService.connState : 0;
        if (!userActionMsg) {
            switch (st) {
                case 1: setActionStatus("● 连接中" + dots + "（隧道慢时要等几秒）", ACCENT); break;
                case 2: setActionStatus("✓ 已连接，Muse 可以操作手机了", ACCENT); break;
                case 3: setActionStatus("● 连接中断，自动重连中（第" + Math.max(1, BridgeService.retryCount) + "次）" + dots, WARN); break;
                case 4: setActionStatus("✗ 令牌不对，回到第 1 步检查", WARN); break;
                case 5: setActionStatus("⛔ 急停已开启", WARN); break;
                default: setActionStatus("○ 服务未启动，点「启动服务」", MUTED);
            }
        }
        if (serviceState != null) {
            String t;
            switch (st) {
                case 1: t = "● 连接中" + dots; break;
                case 2: t = "✓ 已连接，待机中"; break;
                case 3: t = "● 重连中（第" + Math.max(1, BridgeService.retryCount) + "次），不用管它"; break;
                case 4: t = "✗ 令牌不对"; break;
                case 5: t = "⛔ 急停待机"; break;
                default: t = "○ 服务未启动，点顶部「启动服务」";
            }
            setTextIfChanged(serviceState, t, st == 2 ? ACCENT : (st == 3 || st == 4 ? WARN : MUTED));
        }
        // 连接成功自动点亮第4步
        if (st == 2 && !Prefs.sp(this).getBoolean("last_test_ok", false)) {
            Prefs.sp(this).edit().putBoolean("last_test_ok", true).apply();
            refresh();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
        ticker.removeCallbacks(tickRun);
        ticker.post(tickRun);
    }

    @Override
    protected void onPause() {
        ticker.removeCallbacks(tickRun);
        super.onPause();
    }
}
