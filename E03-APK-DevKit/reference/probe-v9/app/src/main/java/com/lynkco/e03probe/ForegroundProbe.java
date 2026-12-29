package com.lynkco.e03probe;

import android.app.ActivityManager;
import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * v6 前台包名判定（H5/H6）：
 *   1. UsageStatsManager（需用户在设置中手动授予「使用情况访问权限」PACKAGE_USAGE_STATS）；
 *   2. ActivityManager.getRunningTasks(1)（普通签名下大概率拿不到，仅作参考）；
 *   3. 桌面包名 resolveActivity(ACTION_MAIN + CATEGORY_HOME)；
 *   4. 导航/沉浸应用隐藏白名单：用户配置 + 自动识别已安装的 autonavi/amap/360/carlink 包。
 *
 * 只读查询，不修改任何系统设置；不使用 dumpsys/无障碍/悬浮窗以外的手段。
 */
final class ForegroundProbe {
    private ForegroundProbe() {}

    static final class Hint {
        boolean usageAccess;
        String usageTop;
        String amTop;
        String launcherPkg;
        boolean whitelistHit;
        String hitPkg;
        String[] whitelist;

        boolean isLauncher(String pkg) {
            if (pkg == null) return false;
            if (launcherPkg != null && launcherPkg.equals(pkg)) return true;
            // 有些 ROM 的默认 HOME 会解析到 android 包（ResolverActivity），此时退回白名单策略
            return false;
        }

        String line() {
            return "usageStatsTop=" + usageTop + " amTop=" + amTop
                    + " whitelistHit=" + whitelistHit + (hitPkg == null ? "" : "(" + hitPkg + ")")
                    + " launcherPkg=" + launcherPkg + " usageAccess=" + usageAccess;
        }
    }

    static boolean hasUsageAccess(Context ctx) {
        try {
            AppOpsManager ops = (AppOpsManager) ctx.getSystemService(Context.APP_OPS_SERVICE);
            if (ops == null) return false;
            int mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(), ctx.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Throwable t) {
            return false;
        }
    }

    static String usageTop(Context ctx) {
        if (!hasUsageAccess(ctx)) return null;
        try {
            UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return null;
            long now = System.currentTimeMillis();
            String lastFg = null;
            long lastTs = 0;
            try {
                UsageEvents events = usm.queryEvents(now - 60000L, now);
                if (events != null) {
                    UsageEvents.Event e = new UsageEvents.Event();
                    while (events.hasNextEvent()) {
                        events.getNextEvent(e);
                        if (e.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                            if (e.getTimeStamp() >= lastTs) {
                                lastTs = e.getTimeStamp();
                                lastFg = e.getPackageName();
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            if (lastFg != null) return lastFg;
            List<UsageStats> stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 60000L, now);
            String best = null;
            long bestTs = 0;
            if (stats != null) {
                for (int i = 0; i < stats.size(); i++) {
                    UsageStats s = stats.get(i);
                    if (s != null && s.getLastTimeUsed() > bestTs) {
                        bestTs = s.getLastTimeUsed();
                        best = s.getPackageName();
                    }
                }
            }
            return best;
        } catch (Throwable t) {
            return null;
        }
    }

    static String amTop(Context ctx) {
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return null;
            List<ActivityManager.RunningTaskInfo> tasks = am.getRunningTasks(1);
            if (tasks != null && !tasks.isEmpty() && tasks.get(0) != null && tasks.get(0).topActivity != null) {
                return tasks.get(0).topActivity.getPackageName();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    static String launcherPackage(Context ctx) {
        try {
            PackageManager pm = ctx.getPackageManager();
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
            String pkg = null;
            if (ri != null && ri.activityInfo != null) pkg = ri.activityInfo.packageName;
            if (pkg != null && !"android".equals(pkg)) return pkg;
            List<ResolveInfo> list = pm.queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY);
            if (list != null) {
                for (int i = 0; i < list.size(); i++) {
                    ResolveInfo r = list.get(i);
                    if (r != null && r.activityInfo != null && r.activityInfo.packageName != null
                            && !"android".equals(r.activityInfo.packageName)) {
                        return r.activityInfo.packageName;
                    }
                }
            }
            return pkg;
        } catch (Throwable t) {
            return null;
        }
    }

    static List<String> buildWhitelist(Context ctx) {
        List<String> out = new ArrayList<String>();
        String custom = OverlayPrefs.getWhitelist(ctx);
        if (custom != null && custom.trim().length() > 0) {
            String[] arr = custom.split(",");
            for (int i = 0; i < arr.length; i++) {
                String p = arr[i].trim();
                if (p.length() > 0 && !out.contains(p)) out.add(p);
            }
        }
        try {
            PackageManager pm = ctx.getPackageManager();
            List<PackageInfo> pkgs = pm.getInstalledPackages(0);
            if (pkgs != null) {
                for (int i = 0; i < pkgs.size(); i++) {
                    PackageInfo pi = pkgs.get(i);
                    if (pi == null || pi.packageName == null) continue;
                    String low = pi.packageName.toLowerCase(Locale.ROOT);
                    if (low.contains("autonavi") || low.contains("amap") || low.contains("qihoo")
                            || low.contains("carlink") || low.contains("com.qihoo360")) {
                        if (!out.contains(pi.packageName)) out.add(pi.packageName);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    static Hint collect(Context ctx) {
        Hint h = new Hint();
        h.usageAccess = hasUsageAccess(ctx);
        h.usageTop = usageTop(ctx);
        h.amTop = amTop(ctx);
        h.launcherPkg = launcherPackage(ctx);
        List<String> wl = buildWhitelist(ctx);
        h.whitelist = wl.toArray(new String[wl.size()]);
        if (h.usageTop != null && wl.contains(h.usageTop)) {
            h.whitelistHit = true;
            h.hitPkg = h.usageTop;
        } else if (h.amTop != null && wl.contains(h.amTop)) {
            h.whitelistHit = true;
            h.hitPkg = h.amTop;
        }
        return h;
    }
}
