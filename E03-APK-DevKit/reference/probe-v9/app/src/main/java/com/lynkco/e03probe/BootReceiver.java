package com.lynkco.e03probe;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * 静态开机广播接收器（v2 保活心跳 + v6 三框浮窗自启 H2/H3/H4）。
 *
 * 收到 BOOT_COMPLETED / LOCKED_BOOT_COMPLETED 时：
 *   1. 立即写高优先级持久日志 BOOT_RECEIVED（action/bootCount/bootMs/overlayPerm），
 *      写入独立 boot-events.txt，不会被业务日志轮转冲掉；
 *   2. 记录最近一次开机广播到 SharedPreferences（供界面/导出查看）；
 *   3. 拉起 ProbeService 做 180 秒心跳（v2 验证）；
 *   4. 若浮窗自启开关为开，拉起 OverlayService（v6 H3：开机广播能否拉起前台服务并 addView）。
 * 同时记录 USER_INITIALIZE / MY_PACKAGE_REPLACED 是否到达（仅观测，不依赖）。
 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? "(null)" : String.valueOf(intent.getAction());
        Context app = context.getApplicationContext();
        int bootCount = BootLog.bootCount(app);
        boolean overlayPerm = false;
        try {
            overlayPerm = Settings.canDrawOverlays(app);
        } catch (Throwable ignored) {
        }
        long bootMs = SystemClock.elapsedRealtime();
        BootLog.append(app, "BOOT_RECEIVED", "action=" + action + " bootCount=" + bootCount
                + " bootMs=" + bootMs + " overlayPerm=" + overlayPerm);
        OverlayPrefs.setLastBoot(app, action, bootCount);

        boolean isBoot = Intent.ACTION_BOOT_COMPLETED.equals(action)
                || "android.intent.action.LOCKED_BOOT_COMPLETED".equals(action);
        if (!isBoot) {
            BootLog.append(app, "BOOT", "收到非开机广播（仅观测）action=" + action);
            return;
        }

        // v2：开机拉起前台服务做 180s 心跳
        try {
            Intent svc = new Intent(app, ProbeService.class);
            svc.putExtra(ProbeService.EXTRA_BOOT_SEC, 180);
            if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(svc);
            else app.startService(svc);
            BootLog.append(app, "BOOT", "已请求启动前台服务（180s 心跳），验证开机后可自启");
        } catch (Throwable t) {
            BootLog.append(app, "BOOT_START_SERVICE_FAILED", "ProbeService " + t);
        }

        // v6：开机拉起三框浮窗前台服务（若用户已开启自启开关）
        if (OverlayPrefs.isEnabled(app)) {
            try {
                Intent os = new Intent(app, OverlayService.class);
                if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(os);
                else app.startService(os);
                BootLog.append(app, "BOOT", "已请求启动 OverlayService（自启三框浮窗）");
            } catch (Throwable t) {
                BootLog.append(app, "BOOT_START_SERVICE_FAILED", "OverlayService " + t);
            }
        } else {
            BootLog.append(app, "BOOT", "浮窗自启开关=关，未启动 OverlayService");
        }
    }
}
