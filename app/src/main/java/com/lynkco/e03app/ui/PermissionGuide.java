package com.lynkco.e03app.ui;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.PowerManager;
import android.provider.Settings;

import com.lynkco.e03app.util.AppLog;

import java.util.ArrayList;
import java.util.List;

/** 五项权限/系统设置状态检测与安全跳转；拒绝或跳转失败不崩溃。 */
public final class PermissionGuide {
    public enum Item {
        LOCATION,
        NOTIFICATION_LISTENER,
        ACCESSIBILITY,
        BATTERY_OPTIMIZATION,
        NOTIFICATIONS
    }

    public static final class Status {
        public final Item item;
        public final String title;
        public final String purpose;
        public final boolean granted;
        public final boolean available;
        public final String manualPath;

        Status(Item item, String title, String purpose, boolean granted, boolean available,
               String manualPath) {
            this.item = item;
            this.title = title;
            this.purpose = purpose;
            this.granted = granted;
            this.available = available;
            this.manualPath = manualPath;
        }
    }

    private PermissionGuide() {
    }

    public static List<Status> snapshot(Context context) {
        List<Status> result = new ArrayList<Status>();
        result.add(buildLocation(context));
        result.add(buildNotificationListener(context));
        result.add(buildAccessibility(context));
        result.add(buildBattery(context));
        result.add(buildNotifications(context));
        return result;
    }

    private static Status buildLocation(Context context) {
        boolean granted;
        try {
            granted = context.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION")
                    == PackageManager.PERMISSION_GRANTED;
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_UI, "检查定位权限失败: " + e.getClass().getSimpleName());
            granted = false;
        }
        return new Status(Item.LOCATION, "蓝牙与定位权限", "用于 BLE 胎压传感器扫描与连接",
                granted, true,
                "系统设置 > 应用和通知 > 领克 03 车机助手 > 权限 > 位置信息 > 允许");
    }

    private static Status buildNotificationListener(Context context) {
        boolean granted = false;
        try {
            String enabled = Settings.Secure.getString(context.getContentResolver(),
                    "enabled_notification_listeners");
            String pkg = context.getPackageName();
            granted = enabled != null && enabled.contains(pkg + "/");
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_UI, "检查通知使用权失败: " + e.getClass().getSimpleName());
        }
        return new Status(Item.NOTIFICATION_LISTENER, "通知使用权", "用于后续通知监听通道，辅助自启与场景判断",
                granted, true,
                "系统设置 > 应用和通知 > 特殊应用权限 > 通知使用权 > 领克 03 车机助手 > 允许");
    }

    private static Status buildAccessibility(Context context) {
        boolean granted = false;
        try {
            String enabled = Settings.Secure.getString(context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            String pkg = context.getPackageName();
            granted = enabled != null && enabled.contains(pkg + "/");
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_UI, "检查无障碍服务失败: " + e.getClass().getSimpleName());
        }
        return new Status(Item.ACCESSIBILITY, "无障碍服务", "可选系统绑定通道，用于提高自启/保活成功率（不保证）",
                granted, true,
                "系统设置 > 无障碍 > 已下载的服务 > 领克 03 车机助手 > 开启");
    }

    private static Status buildBattery(Context context) {
        boolean granted = false;
        boolean available = true;
        try {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                granted = pm.isIgnoringBatteryOptimizations(context.getPackageName());
            } else {
                available = false;
            }
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_UI, "检查电池优化失败: " + e.getClass().getSimpleName());
            available = false;
        }
        return new Status(Item.BATTERY_OPTIMIZATION, "电池优化白名单", "减少系统省电策略对核心服务的限制",
                granted, available,
                "系统设置 > 电池 > 电池优化 > 领克 03 车机助手 > 不优化");
    }

    private static Status buildNotifications(Context context) {
        boolean granted = false;
        boolean available = true;
        try {
            NotificationManager nm = (NotificationManager) context.getSystemService(
                    Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                granted = nm.areNotificationsEnabled();
            } else {
                available = false;
            }
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_UI, "检查通知权限失败: " + e.getClass().getSimpleName());
            available = false;
        }
        return new Status(Item.NOTIFICATIONS, "通知权限", "用于显示核心服务常驻前台通知",
                granted, available,
                "系统设置 > 应用和通知 > 领克 03 车机助手 > 通知 > 允许通知");
    }

    /** 尝试跳转到对应授权页；返回 false 时调用方展示手动路径。 */
    public static boolean open(Activity activity, Item item) {
        if (activity == null || item == null) {
            return false;
        }
        try {
            if (item == Item.LOCATION) {
                boolean granted = activity.checkSelfPermission(
                        "android.permission.ACCESS_FINE_LOCATION")
                        == PackageManager.PERMISSION_GRANTED;
                if (!granted) {
                    activity.requestPermissions(new String[]{
                            "android.permission.ACCESS_FINE_LOCATION",
                            "android.permission.ACCESS_COARSE_LOCATION"}, 4101);
                    return true;
                }
                return startFirst(activity, new Intent[]{
                        appDetailsIntent(activity),
                        new Intent(Settings.ACTION_SETTINGS)});
            }
            if (item == Item.NOTIFICATION_LISTENER) {
                return startFirst(activity, new Intent[]{
                        new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
                        new Intent(Settings.ACTION_SETTINGS)});
            }
            if (item == Item.ACCESSIBILITY) {
                return startFirst(activity, new Intent[]{
                        new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                        new Intent(Settings.ACTION_SETTINGS)});
            }
            if (item == Item.BATTERY_OPTIMIZATION) {
                PowerManager pm = (PowerManager) activity.getSystemService(Context.POWER_SERVICE);
                boolean ignoring = pm != null
                        && pm.isIgnoringBatteryOptimizations(activity.getPackageName());
                if (ignoring) {
                    return startFirst(activity, new Intent[]{
                            new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                            appDetailsIntent(activity)});
                }
                return startFirst(activity, new Intent[]{
                        new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:" + activity.getPackageName())),
                        new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                        appDetailsIntent(activity)});
            }
            if (item == Item.NOTIFICATIONS) {
                Intent notificationSettings = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                notificationSettings.putExtra(Settings.EXTRA_APP_PACKAGE,
                        activity.getPackageName());
                return startFirst(activity, new Intent[]{
                        notificationSettings,
                        appDetailsIntent(activity),
                        new Intent(Settings.ACTION_SETTINGS)});
            }
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_UI, "权限页跳转异常: " + e.getClass().getSimpleName());
        }
        return false;
    }

    private static Intent appDetailsIntent(Context context) {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.parse("package:" + context.getPackageName()));
        return intent;
    }

    private static boolean startFirst(Activity activity, Intent[] candidates) {
        PackageManager pm = activity.getPackageManager();
        for (Intent intent : candidates) {
            try {
                if (intent.resolveActivity(pm) == null) {
                    continue;
                }
                activity.startActivity(intent);
                return true;
            } catch (RuntimeException e) {
                AppLog.w(AppLog.TAG_UI, "跳转失败 " + intent.getAction() + ": "
                        + e.getClass().getSimpleName());
            }
        }
        AppLog.w(AppLog.TAG_UI, "没有可用的设置跳转入口");
        return false;
    }
}
