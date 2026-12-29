package com.lynkco.e03probe;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;

/** 预警弹窗能力探测：应用内 Dialog / 系统悬浮窗 / 前台通知；log 可为 null（服务内调用）。 */
final class AlertProbe {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private AlertProbe() {}

    private static void li(ProbeLog log, String tag, String msg) {
        if (log != null) log.i(tag, msg);
        else android.util.Log.i("E03Probe/" + tag, msg);
    }

    private static void lw(ProbeLog log, String tag, String msg) {
        if (log != null) log.w(tag, msg);
        else android.util.Log.w("E03Probe/" + tag, msg);
    }

    private static void le(ProbeLog log, String tag, String msg) {
        if (log != null) log.e(tag, msg);
        else android.util.Log.e("E03Probe/" + tag, msg);
    }

    static String showInAppDialog(final Context ctx, final ProbeLog log) {
        li(log, "ALERT", "发起应用内预警弹窗测试");
        MAIN.post(new Runnable() {
            @Override public void run() {
                final AlertDialog dlg = new AlertDialog.Builder(ctx)
                        .setTitle("预警弹窗能力测试（非真实告警）")
                        .setMessage("模拟场景：左前轮胎压偏低 220 kPa。\n\n"
                                + "本弹窗仅用于确认车机上能否正常显示告警对话框，不代表真实胎压数据。")
                        .setPositiveButton("知道了", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                li(log, "ALERT", "应用内弹窗已点击确认");
                            }
                        })
                        .setNegativeButton("关闭", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                li(log, "ALERT", "应用内弹窗已关闭");
                            }
                        })
                        .create();
                dlg.setOnDismissListener(new DialogInterface.OnDismissListener() {
                    @Override public void onDismiss(DialogInterface d) {
                        li(log, "ALERT", "应用内弹窗已消失");
                    }
                });
                dlg.show();
                MAIN.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (dlg.isShowing()) {
                            dlg.dismiss();
                            lw(log, "ALERT", "应用内弹窗 15 秒超时自动关闭");
                        }
                    }
                }, 15000);
            }
        });
        return "已发起应用内弹窗（若未显示请查看 logcat）";
    }

    /** 悬浮横幅：未授权时跳授权页（仅 Activity 场景）；服务内调用请用 showOverlayIfGranted。 */
    static String showOverlayBanner(final Context ctx, final ProbeLog log) {
        boolean granted = Settings.canDrawOverlays(ctx);
        li(log, "ALERT", "SYSTEM_ALERT_WINDOW 授权=" + granted);
        if (!granted) {
            MAIN.post(new Runnable() {
                @Override public void run() {
                    try {
                        Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + ctx.getPackageName()));
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        ctx.startActivity(i);
                    } catch (Throwable t) {
                        le(log, "ALERT", "打开悬浮窗授权页失败：" + t);
                    }
                }
            });
            return "悬浮窗权限未授予，已尝试打开授权页；授予后再点一次本按钮";
        }
        return showBannerNow(ctx, log, "已发起悬浮预警横幅（5 秒后自动移除）");
    }

    /** 仅当已授予悬浮窗权限时显示横幅（服务/后台场景使用，不跳授权页）。 */
    static String showOverlayIfGranted(final Context ctx, final ProbeLog log) {
        boolean granted = Settings.canDrawOverlays(ctx);
        li(log, "ALERT", "后台悬浮窗权限=" + (granted ? "已授" : "未授"));
        if (!granted) return "未授悬浮窗权限（后台弹窗只能降级为通知）";
        return showBannerNow(ctx, log, "悬浮预警横幅已显示（5 秒后自动移除）");
    }

    private static String showBannerNow(final Context ctx, final ProbeLog log, final String result) {
        MAIN.post(new Runnable() {
            @Override public void run() {
                final WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
                if (wm == null) {
                    le(log, "ALERT", "无 WindowManager");
                    return;
                }
                final TextView banner = new TextView(ctx);
                banner.setText(" 预警横幅测试（非真实告警）· 左前胎压偏低 ");
                banner.setTextColor(Color.WHITE);
                banner.setBackgroundColor(Color.parseColor("#CCB3261E"));
                banner.setTextSize(18f);
                banner.setPadding(24, 14, 24, 14);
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
                        android.graphics.PixelFormat.TRANSLUCENT);
                lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                lp.y = 60;
                try {
                    wm.addView(banner, lp);
                    li(log, "ALERT", "悬浮预警横幅已显示（5 秒后自动移除）");
                    MAIN.postDelayed(new Runnable() {
                        @Override public void run() {
                            try {
                                wm.removeView(banner);
                                li(log, "ALERT", "悬浮预警横幅已移除");
                            } catch (Throwable t) {
                                lw(log, "ALERT", "移除横幅失败：" + t);
                            }
                        }
                    }, 5000);
                } catch (Throwable t) {
                    le(log, "ALERT", "addView 失败：" + t);
                }
            }
        });
        return result;
    }

    static String showNotification(Context ctx, ProbeLog log) {
        li(log, "ALERT", "发起前台服务通知测试");
        try {
            Intent i = new Intent(ctx, ProbeService.class);
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
            else ctx.startService(i);
            return "已发起通知（若状态栏可见即通道可用，5 秒后自动消失）";
        } catch (Throwable t) {
            le(log, "ALERT", "启动通知服务失败：" + t);
            return "失败：" + t;
        }
    }

    static String permissionSummary(Context ctx) {
        return "悬浮窗权限=" + (Settings.canDrawOverlays(ctx) ? "已授" : "未授");
    }
}
