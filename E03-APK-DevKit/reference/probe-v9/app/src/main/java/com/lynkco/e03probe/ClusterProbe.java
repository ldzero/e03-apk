package com.lynkco.e03probe;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * 车机仪表 / 副屏交互探针。
 *
 * 口径来自 lynkco-oem-enhancer 的 ClusterLyricsService：
 * - DisplayManager.getDisplays() 枚举副屏，createDisplayContext(display) 拿目标屏 WindowManager；
 * - TYPE_APPLICATION_OVERLAY + FLAG_NOT_FOCUSABLE/FLAG_NOT_TOUCHABLE 叠加面板；
 * - 必须查目标屏自己的 density。
 *
 * 本探针只枚举屏幕与显示一条 5 秒自测横幅，不改仪表系统本身。
 */
final class ClusterProbe {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private ClusterProbe() {}

    /** 枚举所有物理屏（含仪表/副屏），并检查目标屏 WindowManager 是否可获取。 */
    static String probeDisplays(Context ctx, ProbeLog log) {
        log.i("CLUSTER", "=== 屏幕/仪表枚举 ===");
        DisplayManager dm = (DisplayManager) ctx.getSystemService(Context.DISPLAY_SERVICE);
        if (dm == null) return "无 DisplayManager";
        Display[] all = dm.getDisplays();
        Display[] pres = dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION);
        StringBuilder sb = new StringBuilder();
        sb.append("物理屏总数=").append(all.length)
                .append("，presentation 类别=").append(pres.length).append('\n');
        if (all.length == 0) return sb.toString();

        for (Display d : all) {
            DisplayMetrics m = new DisplayMetrics();
            d.getRealMetrics(m);
            boolean presentation = false;
            for (Display p : pres) if (p.getDisplayId() == d.getDisplayId()) presentation = true;
            String line = "  ID=" + d.getDisplayId()
                    + " name=" + d.getName()
                    + " " + m.widthPixels + "x" + m.heightPixels
                    + " density=" + m.densityDpi
                    + " flags=" + d.getFlags()
                    + " presentation=" + presentation
                    + (d.getDisplayId() == Display.DEFAULT_DISPLAY ? " (主屏)" : " (副屏候选)");
            sb.append(line).append('\n');
            log.i("CLUSTER", line.trim());

            if (d.getDisplayId() != Display.DEFAULT_DISPLAY) {
                try {
                    Context dc = ctx.createDisplayContext(d);
                    WindowManager wm = dc == null ? null
                            : (WindowManager) dc.getSystemService(Context.WINDOW_SERVICE);
                    log.i("CLUSTER", "  ID=" + d.getDisplayId() + " createDisplayContext/WindowManager="
                            + (wm == null ? "null" : "可用"));
                } catch (Throwable t) {
                    log.w("CLUSTER", "  ID=" + d.getDisplayId() + " createDisplayContext 失败：" + t);
                }
            }
        }
        sb.append("判定：存在 ID>0 的副屏即具备仪表叠加的硬件条件；下一步测悬浮窗叠加权限");
        return sb.toString();
    }

    /** 在副屏（无副屏则退化为主屏）叠加 5 秒测试横幅并自动移除。 */
    static String probeOverlay(final Context ctx, final ProbeLog log) {
        log.i("CLUSTER", "=== 仪表/副屏悬浮叠加自测（5 秒后自动移除）===");
        boolean granted = Settings.canDrawOverlays(ctx);
        log.i("CLUSTER", "SYSTEM_ALERT_WINDOW=" + granted);
        if (!granted) {
            return "悬浮窗权限未授予，无法在仪表/副屏叠加；请先在「预警弹窗」模块授予悬浮窗权限后重试";
        }
        DisplayManager dm = (DisplayManager) ctx.getSystemService(Context.DISPLAY_SERVICE);
        if (dm == null) return "无 DisplayManager";
        Display target = null;
        for (Display d : dm.getDisplays()) {
            if (d.getDisplayId() != Display.DEFAULT_DISPLAY) {
                target = d;
                break;
            }
        }
        boolean onCluster = target != null;
        if (!onCluster) {
            target = dm.getDisplay(Display.DEFAULT_DISPLAY);
        }
        if (target == null) return "无可用 Display";
        final Display display = target;
        final String label = onCluster
                ? "仪表交互测试（非真实告警）· 副屏 ID=" + display.getDisplayId()
                : "仪表交互测试（非真实告警）· 未发现副屏，退化至主屏";
        final CountDown done = new CountDown();
        MAIN.post(new Runnable() {
            @Override public void run() {
            try {
                Context dc = ctx.createDisplayContext(display);
                final WindowManager wm = dc == null ? null
                        : (WindowManager) dc.getSystemService(Context.WINDOW_SERVICE);
                if (wm == null) {
                    log.e("CLUSTER", "目标屏 WindowManager 为 null");
                    done.msg = "失败：目标屏 WindowManager 不可用";
                    done.countDown();
                    return;
                }
                DisplayMetrics m = new DisplayMetrics();
                display.getRealMetrics(m);
                final TextView banner = new TextView(dc);
                banner.setText("  " + label + " · " + m.widthPixels + "x" + m.heightPixels
                        + " @" + m.densityDpi + "dpi  ");
                banner.setTextColor(Color.WHITE);
                banner.setBackgroundColor(Color.parseColor("#CC1F6E8C"));
                banner.setTextSize(16f);
                banner.setPadding(20, 12, 20, 12);
                int type = Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE;
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        type,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT);
                lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                lp.y = 40;
                wm.addView(banner, lp);
                log.i("CLUSTER", "横幅已叠加到 " + label);
                done.msg = "已在 " + (onCluster ? "副屏 ID=" + display.getDisplayId() : "主屏（无副屏）")
                        + " 显示 5 秒测试横幅；若原厂仪表可见即为可叠加";
                MAIN.postDelayed(new Runnable() {
                    @Override public void run() {
                        try {
                            wm.removeView(banner);
                            log.i("CLUSTER", "测试横幅已移除");
                        } catch (Throwable t) {
                            log.w("CLUSTER", "移除横幅失败：" + t);
                        }
                    }
                }, 5000);
            } catch (Throwable t) {
                log.e("CLUSTER", "addView 失败：" + t);
                done.msg = "失败：" + t;
            }
            done.countDown();
            }
        });
        try {
            done.await(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return done.msg;
    }

    private static final class CountDown {
        String msg = "等待叠加结果超时";
        private final Object lock = new Object();
        private boolean finished;

        void countDown() {
            synchronized (lock) {
                finished = true;
                lock.notifyAll();
            }
        }

        void await(long ms) throws InterruptedException {
            synchronized (lock) {
                long end = System.currentTimeMillis() + ms;
                while (!finished) {
                    long remain = end - System.currentTimeMillis();
                    if (remain <= 0) break;
                    lock.wait(remain);
                }
            }
        }
    }
}
