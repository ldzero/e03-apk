package com.lynkco.e03probe;

import android.content.Context;
import android.os.SystemClock;
import android.provider.Settings;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 开机广播与前台服务心跳的持久日志（不依赖 MainActivity / ProbeLog 实例）。
 *
 * 车机路径：getExternalFilesDir(null)/boot-events.txt
 * 用途：冷启动后（即使 App 界面从未打开）确认 BOOT_COMPLETED 是否下发、
 * 前台服务能否从开机广播启动并持续心跳。用 debug-adb.sh collect / boot-log 拉取。
 */
final class BootLog {
    static final String FILE_NAME = "boot-events.txt";
    private static final SimpleDateFormat FMT = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA);

    private BootLog() {}

    static File file(Context ctx) {
        File dir = ctx.getExternalFilesDir(null);
        if (dir == null) dir = ctx.getFilesDir();
        return new File(dir, FILE_NAME);
    }

    static synchronized void append(Context ctx, String tag, String msg) {
        String line;
        synchronized (FMT) {
            line = FMT.format(new Date());
        }
        line = line + " [" + tag + "] " + msg;
        try {
            FileOutputStream out = new FileOutputStream(file(ctx), true);
            try {
                out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
            } finally {
                out.close();
            }
        } catch (IOException ignored) {
        }
        android.util.Log.i("E03Probe/" + tag, msg);
    }

    static int bootCount(Context ctx) {
        try {
            return Settings.Global.getInt(ctx.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        } catch (Throwable t) {
            return -1;
        }
    }

    static String envLine(Context ctx) {
        return "uptime=" + SystemClock.elapsedRealtime() + "ms bootCount=" + bootCount(ctx)
                + " android=" + android.os.Build.VERSION.RELEASE + " sdk=" + android.os.Build.VERSION.SDK_INT;
    }

    static String read(Context ctx) {
        File f = file(ctx);
        if (!f.exists()) return "(无 " + FILE_NAME + "，尚未收到开机广播或服务未写入)";
        try {
            byte[] buf = new byte[(int) f.length()];
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            int n = 0;
            try {
                int r;
                while (n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0) n += r;
            } finally {
                in.close();
            }
            String s = new String(buf, 0, n, StandardCharsets.UTF_8);
            if (s.length() > 8000) s = "...(前略)\n" + s.substring(s.length() - 8000);
            return s;
        } catch (Throwable t) {
            return "(读取 " + FILE_NAME + " 失败：" + t + ")";
        }
    }

    static int count(Context ctx, String needle) {
        String s = read(ctx);
        int count = 0, idx = 0;
        while ((idx = s.indexOf(needle, idx)) >= 0) {
            count++;
            idx += needle.length();
        }
        return count;
    }
}
