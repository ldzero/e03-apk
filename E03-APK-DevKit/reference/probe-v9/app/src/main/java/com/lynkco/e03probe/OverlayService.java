package com.lynkco.e03probe;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * v6 三框浮窗前台服务（H1/H3/H5/H6）。
 *
 * - onCreate 立即 startForeground（避免 startForegroundService 后 5 秒超时崩溃）；
 * - 持有 OverlayController 的三框 2038 窗口；
 * - 每秒评估一次显隐策略（默认仅桌面显示 + 高德/360 等白名单前台隐藏），
 *   状态变化写 VISIBILITY，前台判定写 FOREGROUND_HINT（均落 boot-events.txt 与报告）。
 */
public class OverlayService extends Service {
    static final String EXTRA_MODE = "overlay_mode";
    static final String EXTRA_RELOAD = "overlay_reload";
    private static final String CHANNEL_ID = "e03_overlay_service";
    private static volatile boolean sRunning = false;
    private static volatile boolean sOverlayAttached = false;

    private OverlayController controller;
    private Handler handler;
    private Runnable ticker;
    private Boolean lastShow;
    private String lastReason;
    private String lastHint;
    private long lastHintLogAt;

    static boolean isRunning() {
        return sRunning;
    }

    static boolean isOverlayAttached() {
        return sOverlayAttached;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "E03 浮窗探针", NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
        }
        startForeground(1002, buildNotification());
        sRunning = true;
        log("SERVICE_CREATED", "pid=" + android.os.Process.myPid()
                + " overlayPerm=" + Settings.canDrawOverlays(this));
        controller = new OverlayController(this);
        handler = new Handler(Looper.getMainLooper());
        attachAndEvaluate();
        ticker = new Runnable() {
            @Override public void run() {
                try {
                    evaluate();
                } catch (Throwable t) {
                    log("EVALUATE_FAILED", String.valueOf(t));
                }
                handler.postDelayed(this, 500);
            }
        };
        handler.postDelayed(ticker, 500);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.hasExtra(EXTRA_MODE)) {
            int m = intent.getIntExtra(EXTRA_MODE, -1);
            if (m >= 0 && m <= 2) {
                OverlayPrefs.setMode(this, m);
                if (controller != null && controller.isAttached()) controller.refresh();
                log("MODE_CHANGED", "mode=" + OverlayController.modeName(m));
            }
        }
        if (intent != null && intent.getBooleanExtra(EXTRA_RELOAD, false)
                && controller != null && controller.isAttached()) {
            controller.refresh();
        }
        attachAndEvaluate();
        return START_STICKY;
    }

    private void attachAndEvaluate() {
        if (controller == null) return;
        if (!Settings.canDrawOverlays(this)) {
            sOverlayAttached = false;
            log("OVERLAY_PERMISSION_MISSING", "Settings.canDrawOverlays=false");
            return;
        }
        if (!controller.isAttached()) {
            String err = controller.attach();
            if (err != null) {
                sOverlayAttached = false;
                log("OVERLAY_ADD_FAILED", err);
                return;
            }
        }
        sOverlayAttached = true;
        evaluate();
    }

    private void evaluate() {
        if (!Settings.canDrawOverlays(this)) {
            if (controller != null && controller.isAttached()) controller.detach();
            sOverlayAttached = false;
            if (lastShow == null || lastShow.booleanValue()) {
                lastShow = Boolean.FALSE;
                lastReason = "no_overlay_permission";
                log("VISIBILITY", "show=false reason=no_overlay_permission");
            }
            return;
        }
        ForegroundProbe.Hint hint = ForegroundProbe.collect(this);
        boolean show;
        String reason;
        boolean force = OverlayPrefs.isForceShow(this);
        boolean onlyLauncher = OverlayPrefs.isOnlyLauncher(this);
        if (force) {
            show = true;
            reason = "force_show";
        } else if (!onlyLauncher) {
            if (hint.whitelistHit) {
                show = false;
                reason = "whitelist_hit";
            } else {
                show = true;
                reason = "not_whitelisted";
            }
        } else if (hint.usageTop != null) {
            if (hint.whitelistHit) {
                show = false;
                reason = "whitelist_hit";
            } else if (hint.isLauncher(hint.usageTop)) {
                show = true;
                reason = "launcher_foreground";
            } else {
                show = false;
                reason = "not_launcher:" + hint.usageTop;
            }
        } else {
            // 没有 usage access 时无法可靠判断是否在桌面：默认显示，仅按白名单隐藏
            if (hint.whitelistHit) {
                show = false;
                reason = "whitelist_hit";
            } else {
                show = true;
                reason = "no_usage_access_fallback";
            }
        }

        if (show) {
            if (!controller.isAttached()) {
                String err = controller.attach();
                if (err != null) {
                    show = false;
                    reason = "attach_failed:" + err;
                }
            }
        } else {
            if (controller.isAttached()) controller.detach();
        }
        sOverlayAttached = controller.isAttached();

        if (lastShow == null || lastShow.booleanValue() != show
                || lastReason == null || !lastReason.equals(reason)) {
            lastShow = Boolean.valueOf(show);
            lastReason = reason;
            log("VISIBILITY", "show=" + show + " reason=" + reason + " foregroundHint={" + hint.line() + "}");
        }
        long now = SystemClock.elapsedRealtime();
        String hintLine = hint.line();
        if (lastHint == null || !lastHint.equals(hintLine) || now - lastHintLogAt >= 10000) {
            lastHint = hintLine;
            lastHintLogAt = now;
            log("FOREGROUND_HINT", hintLine);
        }
    }

    private Notification buildNotification() {
        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("E03 三框浮窗探针运行中")
                .setContentText("2038 覆盖已启用（在探针 App 内可停止）")
                .setOngoing(true)
                .build();
    }

    private void log(String event, String msg) {
        BootLog.append(this, "OVERLAY", event + " " + msg);
        ProbeLog log = ProbeLog.sInstance;
        if (log != null) log.writeBlock("OVERLAY/" + event, msg);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        if (handler != null) handler.removeCallbacksAndMessages(null);
        if (controller != null) controller.detach();
        sOverlayAttached = false;
        sRunning = false;
        log("SERVICE_DESTROYED", "coords=" + OverlayController.coordsSummary(this));
        super.onDestroy();
    }
}
