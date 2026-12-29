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

/**
 * 前台服务：通知通道 / 保活心跳 / 开机自启心跳 / 后台弹窗测试。
 *
 * 三种模式（可叠加，由 Intent extras 决定）：
 *   - EXTRA_KEEPALIVE_SEC：手动触发的 N 秒保活心跳（每 10s 一条，写 boot-events.txt）；
 *   - EXTRA_BOOT_SEC：开机广播触发的前台服务心跳，验证冷启动后能否后台常驻；
 *   - EXTRA_BG_ALERT_DELAY_SEC：延迟 N 秒后显示悬浮预警横幅 + 通知，验证后台异常弹窗。
 * 无 extras：显示 5 秒通知后停止（验证通知通道，保持 v1 行为）。
 */
public class ProbeService extends Service {
    static final String EXTRA_KEEPALIVE_SEC = "keepalive_sec";
    static final String EXTRA_BOOT_SEC = "boot_sec";
    static final String EXTRA_BG_ALERT_DELAY_SEC = "bg_alert_delay_sec";

    private static final String CHANNEL_ID = "e03_probe_notification";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int remainingSec;
    private int totalSec;
    private int ticks;
    private long startElapsed;
    private String mode = "NOTIFY";

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "E03 探针通知", NotificationManager.IMPORTANCE_HIGH);
            nm.createNotificationChannel(ch);
        }
        int keepSec = intent == null ? 0 : intent.getIntExtra(EXTRA_KEEPALIVE_SEC, 0);
        int bootSec = intent == null ? 0 : intent.getIntExtra(EXTRA_BOOT_SEC, 0);
        int alertDelay = intent == null ? -1 : intent.getIntExtra(EXTRA_BG_ALERT_DELAY_SEC, -1);

        if (bootSec > 0) {
            mode = "BOOT_HEARTBEAT";
            totalSec = bootSec;
            remainingSec = bootSec;
            ticks = 0;
            startElapsed = SystemClock.elapsedRealtime();
            startForeground(1, buildNotification("开机自启心跳进行中", "目标 " + bootSec + "s，每 10s 一条心跳"));
            write("BOOT_HEARTBEAT", "开机自启心跳启动，目标 " + bootSec + "s；" + BootLog.envLine(this));
            scheduleTick();
            return START_STICKY;
        }
        if (alertDelay >= 0) {
            mode = "BG_ALERT";
            startElapsed = SystemClock.elapsedRealtime();
            startForeground(1, buildNotification("后台弹窗测试已启动", alertDelay + "s 后显示悬浮横幅与通知"));
            write("BG_ALERT", "后台弹窗测试启动，" + alertDelay + "s 后触发（期间可切到后台/熄屏）");
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    String r = AlertProbe.showOverlayIfGranted(ProbeService.this, null);
                    write("BG_ALERT", "触发结果：悬浮横幅=" + r);
                    startForeground(1, buildNotification("后台预警测试（非真实告警）", "若状态栏可见本通知即通知通道可用"));
                    handler.postDelayed(new Runnable() {
                        @Override public void run() {
                            write("BG_ALERT", "后台弹窗测试结束");
                            stopSelf();
                        }
                    }, 8000);
                }
            }, Math.max(1, alertDelay) * 1000L);
            return START_NOT_STICKY;
        }
        if (keepSec > 0) {
            mode = "KEEPALIVE";
            totalSec = keepSec;
            remainingSec = keepSec;
            ticks = 0;
            startElapsed = SystemClock.elapsedRealtime();
            startForeground(1, buildNotification("保活自测进行中", "剩余 " + keepSec + "s，每 10s 一条心跳"));
            write("KEEPALIVE", "保活自测启动，目标 " + keepSec + "s，切后台/熄屏后观察心跳");
            scheduleTick();
            return START_STICKY;
        }
        // 默认：5 秒通知通道测试；或 START_STICKY 被系统重启后兜底
        startForeground(1, buildNotification("预警通知探测（测试）", "若能在状态栏看到本条通知，说明通知通道可用"));
        write("NOTIFY", "通知通道测试（5 秒后自动消失）" + (intent == null ? " [服务被系统重启]" : ""));
        handler.postDelayed(new Runnable() {
            @Override public void run() { stopSelf(); }
        }, 5000);
        return START_NOT_STICKY;
    }

    private void scheduleTick() {
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                remainingSec -= 10;
                ticks++;
                long actual = (SystemClock.elapsedRealtime() - startElapsed) / 1000;
                write(mode, "心跳 #" + ticks + " 计划=" + (totalSec - remainingSec)
                        + "s 实际=" + actual + "s 剩余=" + Math.max(0, remainingSec) + "s");
                if (remainingSec <= 0) {
                    write(mode, "心跳结束：共 " + ticks + " 次，总历时 " + actual + "s");
                    stopSelf();
                } else {
                    startForeground(1, buildNotification("保活自测进行中",
                            "剩余 " + remainingSec + "s，心跳 #" + ticks));
                    scheduleTick();
                }
            }
        }, 10_000);
    }

    private Notification buildNotification(String title, String text) {
        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .build();
    }

    /** 同时写 boot-events.txt（进程被杀/重启后仍可拉取）与 logcat。 */
    private void write(String tag, String msg) {
        BootLog.append(this, tag, msg);
        ProbeLog log = ProbeLog.sInstance;
        if (log != null) log.writeBlock("SERVICE/" + tag, msg);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
