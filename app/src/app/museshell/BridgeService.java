package app.museshell;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

public class BridgeService extends Service {
    private static final String CHANNEL = "muse_bridge";
    private volatile boolean running = false;
    /** 控制台第 3 步打勾用：服务是否在跑。 */
    public static volatile boolean serviceRunning = false;
    /** 连接状态：0未启动 1连接中 2已连接 3重连中 4令牌不对 5急停 */
    public static volatile int connState = 0;
    public static volatile int retryCount = 0;
    public static volatile long lastOkAt = 0;
    private Thread worker;
    private WindowManager wm;
    private View ball;
    private View edgeLight;
    private final android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable edgeHide = new Runnable() {
        @Override public void run() {
            try { if (edgeLight != null) edgeLight.setVisibility(View.GONE); } catch (Exception ignored) {}
        }
    };
    private PowerManager.WakeLock wakeLock;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        serviceRunning = true;
        Ledger.init(this);
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Muse 壳连接", NotificationManager.IMPORTANCE_LOW));
        }
        connState = 1; retryCount = 0;
        startForeground(1, buildNotification("连接中…"));
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "muse:bridge");
        wakeLock.setReferenceCounted(false);
        // Floating ball hidden by default (user request 2026-12-21): service and
        // edge light keep working; console is reachable via notification/app icon.
        // attachBall();
        try {
            Ledger.log(this, "service_start", null);
        } catch (Exception ignored) {
        }
    }

    private Notification buildNotification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        return b.setContentTitle("Muse 壳")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    private volatile String lastNotifText = null;

    private void setNotificationText(String text) {
        if (text.equals(lastNotifText)) return;
        lastNotifText = text;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.notify(1, buildNotification(text));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Liveness is judged by the thread itself, not the running flag: if the
        // worker died (Error, freeze-kill) while the flag stayed set, a plain
        // "start service" tap must still be able to revive it.
        if (worker == null || !worker.isAlive()) {
            running = true;
            worker = new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        loop();
                    } catch (Throwable ignored) {
                    } finally {
                        running = false;
                    }
                }
            }, "muse-bridge");
            worker.setDaemon(true);
            worker.start();
        }
        return START_STICKY;
    }

    private void loop() {
        ToolDispatcher dispatcher = new ToolDispatcher(this);
        long backoff = 1000;
        while (running) {
            try {
                if (Prefs.killSwitch(this)) {
                    connState = 5; setNotificationText("急停已开启，服务待机");
                    Thread.sleep(3000);
                    continue;
                }
                // 已连接时不要每轮长轮询前重置回“连接中”：/poll 会挂起25秒，
                // 重置会导致提示条一直显示连接中、点测试才显示成功。
                if (retryCount > 0) connState = 3;
                else if (lastOkAt == 0) connState = 1;
                String base = Prefs.baseUrl(this);
                String token = Prefs.token(this);
                String dev = Prefs.deviceId(this);
                if (connState != 2) {
                    // 快速探活（同测试连接）：成功立刻显示已连接，不等长轮询返回
                    HttpUtil.Resp pr = HttpUtil.request("POST", base + "/result", token, dev,
                            "{\"id\":\"ping-test\",\"result\":{\"ok\":true}}", 15000, 20000);
                    if (pr.code == 401) {
                        connState = 4; setNotificationText("令牌不对，检查配对设置");
                        Thread.sleep(10000);
                        continue;
                    }
                    if (pr.code == 200) {
                        backoff = 1000; retryCount = 0; connState = 2;
                        lastOkAt = System.currentTimeMillis();
                        setNotificationText("已连接，待机");
                    }
                }
                HttpUtil.Resp r = HttpUtil.request("GET", base + "/poll", token, dev, null, 15000, 45000);
                if (r.code == 401) {
                    connState = 4; setNotificationText("令牌不对，检查配对设置");
                    Thread.sleep(10000);
                    continue;
                }
                if (r.code == 204 || r.body == null || r.body.length() == 0) {
                    backoff = 1000; retryCount = 0; connState = 2; lastOkAt = System.currentTimeMillis();
                    setNotificationText("已连接，待机");
                    continue;
                }
                if (r.code != 200) {
                    Thread.sleep(backoff);
                    backoff = Math.min(backoff * 2, 15000);
                    continue;
                }
                backoff = 1000; retryCount = 0; connState = 2; lastOkAt = System.currentTimeMillis();
                setNotificationText("已连接，执行命令中…");
                JSONObject cmd = new JSONObject(r.body);
                wakeLock.acquire(120000);
                showEdgeLight();
                JSONObject result;
                try {
                    result = dispatcher.dispatch(cmd);
                } finally {
                    if (wakeLock.isHeld()) wakeLock.release();
                    hideEdgeLightDelayed();
                }
                HttpUtil.request("POST", base + "/result", token, dev, result.toString(), 10000, 15000);
                connState = 2; lastOkAt = System.currentTimeMillis(); setNotificationText("已连接，待机");
            } catch (Exception e) {
                try {
                    retryCount++; connState = 3; setNotificationText("连接中断，自动重连中（第" + retryCount + "次）…");
                    Thread.sleep(backoff);
                    backoff = Math.min(backoff * 2, 15000);
                } catch (InterruptedException ignored) {
                    return;
                }
            }
        }
    }

    // ---------- edge light: soft green halo feathering in from the screen
    // edge (no hard border line), brightness flowing around like a marquee --

    private void showEdgeLight() {
        mainHandler.post(new Runnable() {
            @Override public void run() {
                try {
                    mainHandler.removeCallbacks(edgeHide);
                    if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(BridgeService.this)) {
                        try { Ledger.log(BridgeService.this, "edge_light_no_overlay_permission", null); } catch (Exception ignored) {}
                        return;
                    }
                    if (wm == null) wm = (WindowManager) getSystemService(WINDOW_SERVICE);
                    if (edgeLight == null) {
                        edgeLight = new View(BridgeService.this) {
                            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                            private final android.graphics.Path border = new android.graphics.Path();
                            private final android.graphics.Path seg = new android.graphics.Path();
                            private final android.graphics.Path rest = new android.graphics.Path();
                            private final android.graphics.RectF rect = new android.graphics.RectF();
                            private float w26, w22, w14, w11, w6, w45, w5, w24;
                            private final android.graphics.PathMeasure pm = new android.graphics.PathMeasure();
                            private int cachedW = -1, cachedH = -1;
                            private float perimeter = 0f;

                            // Cached blur filters (rebuilt if density changes).
                            private android.graphics.BlurMaskFilter blurWide, blurMid, blurTight;
                            private float blurDensity = -1f;

                            private void rebuild(int w, int h, float d) {
                                // Path sits exactly ON the screen edge: the outer
                                // half of every blurred stroke is clipped off-screen,
                                // so only a soft halo feathering inward remains --
                                // no hard border line, like the reference sample.
                                float r = 32f * d;
                                border.reset();
                                rect.set(0, 0, w, h);
                                border.addRoundRect(rect, r, r, android.graphics.Path.Direction.CW);
                                pm.setPath(border, true);
                                perimeter = pm.getLength();
                                cachedW = w;
                                cachedH = h;
                            }

                            // Draw the stretch of border from `from` to `to` (px along
                            // the perimeter, may wrap past the end).
                            private void drawSegment(android.graphics.Canvas c, float from, float to) {
                                if (perimeter <= 0) return;
                                float a = ((from % perimeter) + perimeter) % perimeter;
                                float b = a + (to - from);
                                seg.reset();
                                if (b <= perimeter) {
                                    pm.getSegment(a, b, seg, true);
                                } else {
                                    pm.getSegment(a, perimeter, seg, true);
                                    rest.reset();
                                    pm.getSegment(0, b - perimeter, rest, true);
                                    seg.addPath(rest);
                                }
                                c.drawPath(seg, p);
                            }

                            @Override protected void onDraw(android.graphics.Canvas c) {
                                super.onDraw(c);
                                int w = getWidth(), h = getHeight();
                                if (w <= 0 || h <= 0) return;
                                float d = getResources().getDisplayMetrics().density;
                                if (w != cachedW || h != cachedH) rebuild(w, h, d);
                                if (d != blurDensity) {
                                    p.setStyle(android.graphics.Paint.Style.STROKE);
                                    p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                                    w26 = 26f * d; w22 = 22f * d; w14 = 14f * d; w11 = 11f * d;
                                    w6 = 6f * d; w45 = 4.5f * d; w5 = 5f * d; w24 = 2.4f * d;
                                    blurDensity = d;
                                    blurWide = new android.graphics.BlurMaskFilter(
                                            10f * d, android.graphics.BlurMaskFilter.Blur.NORMAL);
                                    blurMid = new android.graphics.BlurMaskFilter(
                                            5.5f * d, android.graphics.BlurMaskFilter.Blur.NORMAL);
                                    blurTight = new android.graphics.BlurMaskFilter(
                                            2.8f * d, android.graphics.BlurMaskFilter.Blur.NORMAL);
                                }

                                // Premium breathing halo: narrow (~14dp), delicate
                                // emerald-to-mint gradient, gentle breathing pulse.
                                long now = android.os.SystemClock.uptimeMillis();
                                float breath = 0.82f + 0.18f * (float) Math.sin(now / 900.0);
                                p.setColor(0xFF00C853);
                                p.setMaskFilter(blurWide);
                                p.setAlpha((int) (34 * breath)); p.setStrokeWidth(w26); c.drawPath(border, p);
                                p.setColor(0xFF00E676);
                                p.setMaskFilter(blurMid);
                                p.setAlpha((int) (44 * breath)); p.setStrokeWidth(w14); c.drawPath(border, p);
                                p.setColor(0xFF69F0AE);
                                p.setMaskFilter(blurTight);
                                p.setAlpha((int) (58 * breath)); p.setStrokeWidth(w6); c.drawPath(border, p);
                                // Hairline core: crisp 1.2dp mint thread on the very edge.
                                p.setColor(0xFFCCFFDF);
                                p.setMaskFilter(blurTight);
                                p.setAlpha((int) (90 * breath)); p.setStrokeWidth(w24); c.drawPath(border, p);

                                // Marquee: silky light stream clockwise (~4.5s/lap),
                                // 28 fine steps, cubic ease, long comet trail.
                                float phase = (now % 4500L) / 4500f;
                                float head = phase * perimeter;
                                float trail = perimeter * 0.42f;
                                int steps = 28;
                                for (int i = steps - 1; i >= 0; i--) {
                                    float f0 = head - trail * (i + 1) / steps;
                                    float f1 = head - trail * i / steps;
                                    float k = 1f - (float) i / steps;
                                    float kk = k * k * k;
                                    p.setColor(0xFF00E676);
                                    p.setMaskFilter(blurWide);
                                    p.setAlpha((int) (70 * kk * breath));
                                    p.setStrokeWidth(w22);
                                    drawSegment(c, f0, f1);
                                    p.setColor(0xFF69F0AE);
                                    p.setMaskFilter(blurMid);
                                    p.setAlpha((int) (95 * kk * breath));
                                    p.setStrokeWidth(w11);
                                    drawSegment(c, f0, f1);
                                    p.setColor(0xFFE8FFF1);
                                    p.setMaskFilter(blurTight);
                                    p.setAlpha((int) (120 * kk * kk * breath));
                                    p.setStrokeWidth(w45);
                                    drawSegment(c, f0, f1);
                                }
                                // Pearl head: soft white-green spark, feathered.
                                p.setColor(0xFFF4FFF8);
                                p.setMaskFilter(blurTight);
                                p.setAlpha(165);
                                p.setStrokeWidth(w5);
                                drawSegment(c, head - perimeter * 0.018f, head);
                                p.setMaskFilter(null);

                                if (getVisibility() == View.VISIBLE) postInvalidateDelayed(16);
                            }
                        };
                        edgeLight.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
                        edgeLight.setBackgroundColor(Color.TRANSPARENT);
                        edgeLight.setFitsSystemWindows(false);
                        edgeLight.setPadding(0, 0, 0, 0);
                        // Full physical screen incl. status-bar area: explicit real
                        // size + LAYOUT_IN_SCREEN + LAYOUT_NO_LIMITS so the window
                        // is not inset below the status bar (top was truncated).
                        android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
                        wm.getDefaultDisplay().getRealMetrics(dm);
                        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                                dm.widthPixels, dm.heightPixels,
                                Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                        | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                                        | WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR,
                                PixelFormat.TRANSLUCENT);
                        if (Build.VERSION.SDK_INT >= 28) {
                            lp.layoutInDisplayCutoutMode =
                                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                        }
                        lp.gravity = Gravity.TOP | Gravity.START;
                        lp.x = 0;
                        lp.y = 0;
                        lp.alpha = 1.0f;
                        wm.addView(edgeLight, lp);
                    }
                    edgeLight.setVisibility(View.VISIBLE);
                    edgeLight.bringToFront();
                    edgeLight.invalidate();
                    edgeLight.requestLayout();
                } catch (Exception e) {
                    try {
                        org.json.JSONObject d = new org.json.JSONObject();
                        d.put("error", String.valueOf(e));
                        Ledger.log(BridgeService.this, "edge_light_error", d);
                    } catch (Exception ignored) {}
                }
            }
        });
    }

    private void hideEdgeLightDelayed() {
        mainHandler.removeCallbacks(edgeHide);
        mainHandler.postDelayed(edgeHide, 6000);
    }

    // ---------- floating ball: tap opens console, long-press toggles kill switch ----------

    private void attachBall() {
        try {
            if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) return;
            wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            final TextView tv = new TextView(this);
            tv.setText("M");
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(18);
            tv.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
            gd.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            gd.setColor(0xCC2962FF);
            tv.setBackground(gd);
            int size = 120;
            final WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    size, size,
                    Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.END;
            lp.x = 24;
            lp.y = 240;
            tv.setOnTouchListener(new View.OnTouchListener() {
                private int startX, startY;
                private float touchX, touchY;
                private long downAt;
                private boolean longFired;

                @Override
                public boolean onTouch(View v, MotionEvent e) {
                    switch (e.getAction()) {
                        case MotionEvent.ACTION_DOWN:
                            startX = lp.x;
                            startY = lp.y;
                            touchX = e.getRawX();
                            touchY = e.getRawY();
                            downAt = System.currentTimeMillis();
                            break;
                        case MotionEvent.ACTION_MOVE:
                            lp.x = startX - (int) (e.getRawX() - touchX);
                            lp.y = startY + (int) (e.getRawY() - touchY);
                            try { wm.updateViewLayout(tv, lp); } catch (Exception ignored) {}
                            break;
                        case MotionEvent.ACTION_UP:
                            long held = System.currentTimeMillis() - downAt;
                            int moved = Math.abs((int) (e.getRawX() - touchX))
                                    + Math.abs((int) (e.getRawY() - touchY));
                            if (held >= 800 && moved < 20) {
                                boolean on = !Prefs.killSwitch(BridgeService.this);
                                Prefs.setKillSwitch(BridgeService.this, on);
                                Toast.makeText(BridgeService.this,
                                        on ? "急停已开启" : "急停已关闭", Toast.LENGTH_SHORT).show();
                            } else if (moved < 20) {
                                Intent open = new Intent(BridgeService.this, MainActivity.class);
                                open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                startActivity(open);
                            }
                            break;
                    }
                    return true;
                }
            });
            ball = tv;
            wm.addView(tv, lp);
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onDestroy() {
        serviceRunning = false;
        running = false;
        if (worker != null) worker.interrupt();
        if (wm != null && ball != null) {
            try { wm.removeView(ball); } catch (Exception ignored) {}
        }
        if (wm != null && edgeLight != null) {
            try { wm.removeView(edgeLight); } catch (Exception ignored) {}
        }
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        try { Ledger.log(this, "service_stop", null); } catch (Exception ignored) {}
        super.onDestroy();
    }
}
