package com.lynkco.e03probe;

import android.app.ActivityManager;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 开机与保活链路探针（只读检查 + 探针自身前台服务自测）。
 *
 * 不静态注册 BOOT_COMPLETED、不修改系统设置；
 * 只采集系统启动时间、电池优化白名单、进程优先级、安卓 10 相关系统开关，
 * 并动态监听蓝牙开关广播与前台服务 5 分钟心跳。
 */
final class KeepAliveProbe {
    private static final long PROCESS_START_ELAPSED = SystemClock.elapsedRealtime();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private KeepAliveProbe() {}

    static String checkEnvironment(Context ctx, ProbeLog log) {
        log.i("KEEP", "=== 开机与保活环境检查 ===");
        StringBuilder sb = new StringBuilder();

        long nowElapsed = SystemClock.elapsedRealtime();
        long bootElapsed = System.currentTimeMillis() - nowElapsed;
        long uptimeMin = nowElapsed / 60_000;
        long appStartAfterBootSec = PROCESS_START_ELAPSED / 1000;
        sb.append("系统已运行 ").append(uptimeMin).append(" 分钟")
                .append("（bootTime≈").append(bootElapsed).append("）")
                .append("，本进程启动于开机后 ").append(appStartAfterBootSec).append(" 秒\n");

        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                sb.append("电池优化忽略白名单=")
                        .append(pm.isIgnoringBatteryOptimizations(ctx.getPackageName()) ? "是" : "否")
                        .append(" | 屏幕=").append(pm.isScreenOn() ? "亮" : "灭").append('\n');
            }
        } catch (Throwable t) {
            sb.append("PowerManager 读取失败：").append(t).append('\n');
        }

        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            List<ActivityManager.RunningAppProcessInfo> list = am == null ? null : am.getRunningAppProcesses();
            if (list != null) {
                for (ActivityManager.RunningAppProcessInfo p : list) {
                    if (ctx.getPackageName().equals(p.processName)) {
                        sb.append("进程 importance=").append(p.importance)
                                .append("（100=前台/400=后台/500=缓存）").append('\n');
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        try {
            int adb = Settings.Global.getInt(ctx.getContentResolver(), Settings.Global.ADB_ENABLED, -1);
            int locMode = Settings.Secure.getInt(ctx.getContentResolver(), Settings.Secure.LOCATION_MODE, -1);
            sb.append("ADB 开关=").append(adb == 1 ? "开" : adb == 0 ? "关" : "不可读")
                    .append(" | 定位模式=").append(locMode).append('\n');
        } catch (Throwable ignored) {
        }

        sb.append("BOOT_COUNT=").append(BootLog.bootCount(ctx)).append('\n');
        int bootEvents = BootLog.count(ctx, "[BOOT] 收到广播");
        sb.append("开机广播到达记录=").append(bootEvents).append(" 条")
                .append("（v2 已静态注册 BOOT_COMPLETED 接收器；断电重启后查看 boot-events.txt）\n");
        sb.append("BOOT_COMPLETED 验证：执行 debug-adb.sh boot-log 或点「查看开机事件与心跳日志」；")
                .append("若重启后无 [BOOT] 行，说明该车机冷启动不下发开机广播，需改用其它自启入口\n");
        sb.append("前台服务保活：点「5 分钟前台服务保活自测」后切后台/熄屏，")
                .append("观察 boot-events.txt / logcat 中 KEEPALIVE 心跳是否连续");
        log.i("KEEP", sb.toString());
        return sb.toString();
    }

    /** 申请电池优化白名单（跳系统授权弹窗，用户手动点允许）。 */
    static String requestIgnoreBatteryOptimization(Context ctx, ProbeLog log) {
        log.i("KEEP", "=== 申请电池优化白名单 ===");
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            if (pm != null && pm.isIgnoringBatteryOptimizations(ctx.getPackageName())) {
                String s = "电池优化忽略白名单=已是（无需再申请）";
                log.i("KEEP", s);
                return s;
            }
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + ctx.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                ctx.startActivity(i);
                String s = "已跳转系统「忽略电池优化」授权弹窗，请点允许；返回后重新检查环境";
                log.i("KEEP", s);
                return s;
            } catch (Throwable t1) {
                Intent i2 = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
                i2.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i2);
                String s = "直接请求失败（" + t1 + "），已跳转电池优化列表页，请手动找到本应用设为不优化";
                log.w("KEEP", s);
                return s;
            }
        } catch (Throwable t) {
            log.e("KEEP", "申请白名单失败：" + t);
            return "失败：" + t;
        }
    }

    /** 查看开机广播与前台服务心跳持久日志（boot-events.txt）。 */
    static String bootStatus(Context ctx, ProbeLog log) {
        StringBuilder sb = new StringBuilder();
        sb.append("开机事件与心跳日志（boot-events.txt）\n");
        sb.append("当前 ").append(BootLog.envLine(ctx)).append('\n');
        sb.append("BOOT 广播到达=").append(BootLog.count(ctx, "[BOOT] 收到广播")).append(" 条")
                .append(" | BOOT_HEARTBEAT 心跳=").append(BootLog.count(ctx, "[BOOT_HEARTBEAT] 心跳")).append(" 条")
                .append(" | KEEPALIVE 心跳=").append(BootLog.count(ctx, "[KEEPALIVE] 心跳")).append(" 条").append('\n');
        sb.append("--- 最近日志 ---\n").append(BootLog.read(ctx));
        log.i("BOOT", sb.toString());
        return sb.toString();
    }

    /** 启动 5 分钟前台服务心跳自测（非阻塞，结果写 logcat 与报告）。 */
    static String startForegroundSurvival(Context ctx, ProbeLog log, int seconds) {
        log.i("KEEP", "=== 启动前台服务保活自测 " + seconds + "s（每 10s 一条心跳）===");
        try {
            Intent i = new Intent(ctx, ProbeService.class);
            i.putExtra(ProbeService.EXTRA_KEEPALIVE_SEC, seconds);
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
            else ctx.startService(i);
            return "已启动 " + seconds + " 秒前台保活自测；请切到后台或熄屏，"
                    + "之后回到本页查看日志中 KEEPALIVE 心跳是否连续、有无中断";
        } catch (Throwable t) {
            log.e("KEEP", "启动前台服务失败：" + t);
            return "失败：" + t;
        }
    }

    /** 动态监听蓝牙状态广播 25 秒，验证蓝牙开关事件能否作为拉起/恢复触发。 */
    static String probeBluetoothBroadcast(Context ctx, ProbeLog log, int seconds) {
        log.i("KEEP", "=== 蓝牙状态广播监听 " + seconds + "s（此时请开关一次车机蓝牙）===");
        AtomicInteger count = new AtomicInteger();
        StringBuilder detail = new StringBuilder();
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1);
                String s = intent.getAction() + " state=" + state;
                count.incrementAndGet();
                detail.append(s).append('\n');
                log.i("KEEP/BT", s);
            }
        };
        IntentFilter filter = new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
        filter.addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED);
        try {
            ctx.registerReceiver(receiver, filter, null, MAIN);
        } catch (Throwable t) {
            return "监听注册失败：" + t;
        }
        final CountDownLatch latch = new CountDownLatch(1);
        MAIN.postDelayed(new Runnable() {
            @Override public void run() { latch.countDown(); }
        }, seconds * 1000L);
        try {
            latch.await(seconds + 5L, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            try {
                ctx.unregisterReceiver(receiver);
            } catch (Throwable ignored) {
            }
        }
        String s = "蓝牙广播监听结束：收到 " + count.get() + " 条\n"
                + (detail.length() == 0 ? "（未收到；请确认期间开关过蓝牙）\n" : detail)
                + "判定：可收到即具备「蓝牙状态变化触发自检」条件";
        log.i("KEEP", s);
        return s;
    }
}
