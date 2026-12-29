package com.lynkco.e03probe;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * v9 自启动触发通道：
 *   E03 的 AppPolicyManager 会拦截第三方 BOOT_COMPLETED，因此改用系统启动后
 *   主动绑定的组件（NotificationListenerService / AccessibilityService）和
 *   JobScheduler persisted job 作为替代触发源；任一路由触发后写 TRIGGER 日志
 *   并按浮窗自启开关拉起 OverlayService。
 */
final class BootTrigger {
    static final int JOB_ID = 0xE0301;
    private static final String KEY_JOB_LAST_BOOT = "trigger_job_last_boot";

    private BootTrigger() {}

    static void onTrigger(Context ctx, String source) {
        Context app = ctx.getApplicationContext();
        int bootCount = BootLog.bootCount(app);
        long bootMs = SystemClock.elapsedRealtime();
        boolean overlayPerm = false;
        try {
            overlayPerm = Settings.canDrawOverlays(app);
        } catch (Throwable ignored) {
        }
        BootLog.append(app, "TRIGGER", "source=" + source + " bootCount=" + bootCount
                + " bootMs=" + bootMs + " overlayPerm=" + overlayPerm);
        OverlayPrefs.setLastTrigger(app, source, bootCount, bootMs);
        if (!OverlayPrefs.isEnabled(app)) {
            BootLog.append(app, "TRIGGER", "source=" + source + " 浮窗自启开关=关，未启动 OverlayService");
            return;
        }
        try {
            Intent os = new Intent(app, OverlayService.class);
            if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(os);
            else app.startService(os);
            BootLog.append(app, "TRIGGER", "source=" + source + " 已请求启动 OverlayService");
        } catch (Throwable t) {
            BootLog.append(app, "TRIGGER_START_FAILED", "source=" + source + " " + t);
        }
    }

    static void scheduleJob(Context ctx) {
        Context app = ctx.getApplicationContext();
        try {
            JobScheduler js = (JobScheduler) app.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) {
                BootLog.append(app, "TRIGGER/JOB", "JobScheduler=null");
                return;
            }
            JobInfo.Builder b = new JobInfo.Builder(JOB_ID, new ComponentName(app, BootJobService.class))
                    .setPersisted(true)
                    .setMinimumLatency(5_000L)
                    .setOverrideDeadline(30_000L);
            int r = js.schedule(b.build());
            BootLog.append(app, "TRIGGER/JOB", "schedule result=" + r + " jobId=" + JOB_ID
                    + " persisted=true minLatency=5s deadline=30s");
        } catch (Throwable t) {
            BootLog.append(app, "TRIGGER/JOB", "schedule failed " + t);
        }
    }

    static void cancelJob(Context ctx) {
        try {
            JobScheduler js = (JobScheduler) ctx.getApplicationContext()
                    .getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js != null) js.cancel(JOB_ID);
            BootLog.append(ctx, "TRIGGER/JOB", "cancel jobId=" + JOB_ID);
        } catch (Throwable t) {
            BootLog.append(ctx, "TRIGGER/JOB", "cancel failed " + t);
        }
    }

    static boolean isJobPending(Context ctx) {
        try {
            JobScheduler js = (JobScheduler) ctx.getApplicationContext()
                    .getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) return false;
            for (JobInfo ji : js.getAllPendingJobs()) {
                if (ji.getId() == JOB_ID) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    static String statusShort(Context ctx) {
        String nl = "";
        try {
            nl = Settings.Secure.getString(ctx.getContentResolver(), "enabled_notification_listeners");
        } catch (Throwable ignored) {
        }
        boolean nlOn = nl != null && nl.contains(ctx.getPackageName());
        int accEnabled = 0;
        String accList = "";
        try {
            accEnabled = Settings.Secure.getInt(ctx.getContentResolver(), "accessibility_enabled", 0);
        } catch (Throwable ignored) {
        }
        try {
            accList = Settings.Secure.getString(ctx.getContentResolver(), "enabled_accessibility_services");
        } catch (Throwable ignored) {
        }
        boolean accOn = accEnabled == 1 && accList != null && accList.contains(ctx.getPackageName());
        return "通知监听=" + (nlOn ? "已授权" : "未授权")
                + " | 无障碍=" + (accOn ? "已启用" : "未启用")
                + " | JobScheduler=" + (isJobPending(ctx) ? "待执行" : "未调度")
                + " | 最近触发=" + OverlayPrefs.getLastTrigger(ctx);
    }

    static String status(Context ctx) {
        StringBuilder sb = new StringBuilder("v9 自启动触发通道状态\n");
        sb.append("BOOT_COUNT=").append(BootLog.bootCount(ctx))
                .append(" uptime=").append(SystemClock.elapsedRealtime()).append("ms\n");
        sb.append(statusShort(ctx)).append('\n');
        String nl = "";
        try {
            nl = Settings.Secure.getString(ctx.getContentResolver(), "enabled_notification_listeners");
        } catch (Throwable ignored) {
        }
        sb.append("enabled_notification_listeners=").append(nl).append('\n');
        int accEnabled = 0;
        String accList = "";
        try {
            accEnabled = Settings.Secure.getInt(ctx.getContentResolver(), "accessibility_enabled", 0);
        } catch (Throwable ignored) {
        }
        try {
            accList = Settings.Secure.getString(ctx.getContentResolver(), "enabled_accessibility_services");
        } catch (Throwable ignored) {
        }
        sb.append("accessibility_enabled=").append(accEnabled)
                .append(" enabled_accessibility_services=").append(accList).append('\n');
        sb.append("JobScheduler jobId=").append(JOB_ID)
                .append(" pending=").append(isJobPending(ctx)).append('\n');
        sb.append("最近开机广播=").append(OverlayPrefs.getLastBoot(ctx)).append('\n');
        sb.append("最近触发=").append(OverlayPrefs.getLastTrigger(ctx)).append('\n');
        sb.append("浮窗自启开关=").append(OverlayPrefs.isEnabled(ctx) ? "开" : "关")
                .append(" 悬浮窗权限=").append(Settings.canDrawOverlays(ctx) ? "已授" : "未授").append('\n');
        sb.append("ADB 授权/触发命令：\n");
        sb.append("  adb shell cmd notification allow_listener ").append(ctx.getPackageName())
                .append("/.BootNotificationListener\n");
        sb.append("  adb shell settings put secure enabled_notification_listeners ")
                .append(ctx.getPackageName()).append("/.BootNotificationListener\n");
        sb.append("  adb shell settings put secure enabled_accessibility_services ")
                .append(ctx.getPackageName()).append("/.BootAccessibilityService\n");
        sb.append("  adb shell settings put secure accessibility_enabled 1\n");
        sb.append("  adb shell cmd jobscheduler run -f ").append(ctx.getPackageName())
                .append(" ").append(JOB_ID).append('\n');
        return sb.toString();
    }
}
