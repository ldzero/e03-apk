package com.lynkco.e03probe;

import android.content.Context;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * v6 浮窗探针状态面板与诊断导出（H1-H6 证据）。
 *
 * 导出位置：应用外部私有目录 E03Probe/summary.txt + E03Probe/logs/（可用 adb pull 拉取），
 * 不需要存储权限、不联网。
 */
final class OverlayProbe {
    private OverlayProbe() {}

    static String statusShort(Context ctx) {
        StringBuilder sb = new StringBuilder();
        boolean perm = Settings.canDrawOverlays(ctx);
        sb.append("悬浮窗权限=").append(perm ? "已授" : "未授")
                .append(" | BOOT_COUNT=").append(BootLog.bootCount(ctx))
                .append(" | 服务=").append(OverlayService.isRunning() ? "运行中" : "未运行")
                .append(" | 浮窗=").append(OverlayService.isOverlayAttached() ? "已添加" : "未添加").append('\n');
        sb.append("最近开机广播：").append(OverlayPrefs.getLastBoot(ctx)).append('\n');
        sb.append("模式=").append(OverlayController.modeName(OverlayPrefs.getMode(ctx)))
                .append(" | 仅桌面显示=").append(OverlayPrefs.isOnlyLauncher(ctx) ? "开" : "关")
                .append(" | 强制显示=").append(OverlayPrefs.isForceShow(ctx) ? "开" : "关")
                .append(" | 自启开关=").append(OverlayPrefs.isEnabled(ctx) ? "开" : "关").append('\n');
        ForegroundProbe.Hint h = ForegroundProbe.collect(ctx);
        sb.append("前台判定：").append(h.line()).append('\n');
        sb.append("坐标：").append(OverlayController.coordsSummary(ctx)).append('\n');
        try {
            WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
            DisplayMetrics dm = new DisplayMetrics();
            if (wm != null) wm.getDefaultDisplay().getRealMetrics(dm);
            sb.append("屏幕=").append(dm.widthPixels).append('x').append(dm.heightPixels)
                    .append(" density=").append(dm.density).append(" dpi=").append(dm.densityDpi).append('\n');
        } catch (Throwable ignored) {
        }
        sb.append("ADB 授权：adb shell appops set ").append(ctx.getPackageName())
                .append(" SYSTEM_ALERT_WINDOW allow\n");
        sb.append("使用情况访问：adb shell appops set ").append(ctx.getPackageName())
                .append(" GET_USAGE_STATS allow（或在系统设置中手动开启）");
        return sb.toString();
    }

    static String status(Context ctx, ProbeLog log) {
        String s = "三框浮窗探针状态\n" + statusShort(ctx) + "\n";
        if (log != null) log.writeBlock("OVERLAY/STATUS", s);
        BootLog.append(ctx, "OVERLAY", "STATUS " + s.replace('\n', ' '));
        return s;
    }

    static String export(Context ctx, ProbeLog log) {
        StringBuilder res = new StringBuilder("浮窗探针诊断导出\n");
        File base = ctx.getExternalFilesDir(null);
        if (base == null) base = ctx.getFilesDir();
        File dir = new File(base, "E03Probe");
        File logsDir = new File(dir, "logs");
        if (!dir.exists()) dir.mkdirs();
        if (!logsDir.exists()) logsDir.mkdirs();

        int files = 0;
        long totalBytes = 0;
        int dropped = 0;

        String ts;
        try {
            ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
        } catch (Throwable t) {
            ts = String.valueOf(System.currentTimeMillis());
        }
        StringBuilder summary = new StringBuilder();
        summary.append("==== E03 三框浮窗探针诊断快照 ====\n");
        summary.append("导出时间=").append(ts).append('\n');
        summary.append("包名=").append(ctx.getPackageName()).append('\n');
        summary.append("---- 状态 ----\n").append(statusShort(ctx)).append('\n');
        summary.append("---- H1-H6 关键证据 ----\n");
        summary.append("H1 2038 浮窗：canDrawOverlays=").append(Settings.canDrawOverlays(ctx))
                .append(" serviceRunning=").append(OverlayService.isRunning())
                .append(" overlayAttached=").append(OverlayService.isOverlayAttached())
                .append(" mode=").append(OverlayController.modeName(OverlayPrefs.getMode(ctx))).append('\n');
        summary.append("H2 开机广播：BOOT_COUNT=").append(BootLog.bootCount(ctx))
                .append(" lastBoot=").append(OverlayPrefs.getLastBoot(ctx)).append('\n');
        summary.append("H3 开机拉起服务：查 logs/boot-events.txt 的 BOOT_RECEIVED / BOOT / SERVICE_CREATED / OVERLAY_ADDED\n");
        summary.append("H4 权限跨重启：canDrawOverlays=").append(Settings.canDrawOverlays(ctx)).append('\n');
        ForegroundProbe.Hint h = ForegroundProbe.collect(ctx);
        summary.append("H5/H6 显隐与前台判定：").append(h.line()).append('\n');
        summary.append("---- 坐标表 ----\n").append(OverlayController.coordsSummary(ctx)).append('\n');
        summary.append("---- boot-events.txt 最近 4000 字 ----\n");
        String boot = BootLog.read(ctx);
        if (boot.length() > 4000) boot = boot.substring(boot.length() - 4000);
        summary.append(boot).append('\n');

        File summaryFile = new File(dir, "summary.txt");
        if (writeText(summaryFile, summary.toString())) {
            files++;
            totalBytes += summaryFile.length();
        } else {
            dropped++;
        }
        File coordsFile = new File(dir, "coords.txt");
        if (writeText(coordsFile, OverlayController.coordsSummary(ctx) + "\n")) {
            files++;
            totalBytes += coordsFile.length();
        } else {
            dropped++;
        }
        // 复制已有日志
        copyIfExists(new File(base, BootLog.FILE_NAME), new File(logsDir, BootLog.FILE_NAME), res);
        if (log != null) {
            copyIfExists(new File(log.reportPath()), new File(logsDir, "probe-report.txt"), res);
            copyIfExists(new File(log.summaryPath()), new File(logsDir, "probe-summary.txt"), res);
        }
        files += 3;
        res.append("导出目录=").append(dir.getAbsolutePath()).append('\n');
        res.append("summary=").append(summaryFile.getAbsolutePath()).append(" bytes=").append(summaryFile.length()).append('\n');
        res.append("coords=").append(coordsFile.getAbsolutePath()).append('\n');
        res.append("logs=").append(logsDir.getAbsolutePath()).append('\n');
        res.append("PROBE_EXPORT file=").append(summaryFile.getAbsolutePath())
                .append(" bytes=").append(totalBytes).append(" droppedCount=").append(dropped).append('\n');
        BootLog.append(ctx, "OVERLAY", "PROBE_EXPORT file=" + summaryFile.getAbsolutePath()
                + " bytes=" + totalBytes + " droppedCount=" + dropped);
        if (log != null) log.writeBlock("OVERLAY/PROBE_EXPORT", res.toString());
        return res.toString();
    }

    private static void copyIfExists(File src, File dst, StringBuilder res) {
        if (src == null || !src.isFile()) {
            res.append("跳过（不存在）：").append(src == null ? "null" : src.getName()).append('\n');
            return;
        }
        FileInputStream in = null;
        FileOutputStream out = null;
        try {
            in = new FileInputStream(src);
            out = new FileOutputStream(dst);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
            res.append("已复制：").append(src.getName()).append(" -> ").append(dst.getAbsolutePath())
                    .append(" bytes=").append(dst.length()).append('\n');
        } catch (Throwable t) {
            res.append("复制失败：").append(src.getName()).append(" ").append(t).append('\n');
        } finally {
            if (in != null) { try { in.close(); } catch (Throwable ignored) {} }
            if (out != null) { try { out.close(); } catch (Throwable ignored) {} }
        }
    }

    private static boolean writeText(File f, String text) {
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(f);
            out.write(text.getBytes("UTF-8"));
            out.flush();
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            if (out != null) { try { out.close(); } catch (Throwable ignored) {} }
        }
    }
}
