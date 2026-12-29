package com.lynkco.e03probe;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.StatFs;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * v3：内置高德与车机能力只读探测（不联网、不安装、不修改任何系统设置）。
 *
 * 目的：
 *   1. 查内置高德（autonavi/amap/gaode）的包名、版本、签名、系统/特权标志、安装来源、权限，
 *      判断「能否被公开版覆盖升级」以及「是否系统特权应用」；
 *   2. 只读扫描内置高德 APK 的 dex 字符串，看是否引用 ECARX DIM 接口
 *      （diminteraction / DimInteraction / INaviInteraction），验证「高德→仪表走 DimInteraction」；
 *      同时统计「红绿灯」等字样出现次数（仅作线索，不代表功能可用）；
 *   3. 记录 ABI、内存、存储、应用商店/OTA 候选包，为「装共存版高德 9.x」评估兼容性与更新渠道。
 */
final class MapProbe {
    private MapProbe() {}

    private static final String[] KEYWORDS = new String[]{
            "diminteraction", "DimInteraction", "INaviInteraction", "ecarx",
            "红绿灯", "红绿灯倒计时", "traffic_light", "trafficLight"
    };

    static String inspect(Context ctx, ProbeLog log) {
        log.i("MAP", "=== 内置高德与车机能力只读探测 ===");
        StringBuilder sb = new StringBuilder("内置高德与车机能力只读探测\n");

        sb.append("ABI=").append(join(Build.SUPPORTED_ABIS)).append(" CPU_ABI=").append(Build.CPU_ABI).append('\n');
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                sb.append("内存：total=").append(mb(mi.totalMem)).append("MB avail=").append(mb(mi.availMem))
                        .append("MB lowMemory=").append(mi.lowMemory).append('\n');
            }
        } catch (Throwable t) {
            sb.append("内存读取失败：").append(t).append('\n');
        }
        sb.append("运行时最大堆=").append(mb(Runtime.getRuntime().maxMemory())).append("MB\n");
        try {
            StatFs sf = new StatFs(ctx.getFilesDir().getAbsolutePath());
            sb.append("数据分区：total=").append(gb(sf.getTotalBytes())).append("GB avail=")
                    .append(gb(sf.getAvailableBytes())).append("GB\n");
        } catch (Throwable t) {
            sb.append("存储读取失败：").append(t).append('\n');
        }

        PackageManager pm = ctx.getPackageManager();
        List<PackageInfo> pkgs;
        try {
            pkgs = pm.getInstalledPackages(PackageManager.GET_SIGNATURES | PackageManager.GET_PERMISSIONS);
        } catch (Throwable t) {
            String msg = "枚举已安装包失败：" + t;
            sb.append(msg).append('\n');
            log.w("MAP", msg);
            return sb.toString();
        }
        List<PackageInfo> mapApps = new ArrayList<PackageInfo>();
        List<String> storeCandidates = new ArrayList<String>();
        for (int i = 0; i < pkgs.size(); i++) {
            PackageInfo pi = pkgs.get(i);
            if (pi == null || pi.packageName == null) continue;
            String low = pi.packageName.toLowerCase(Locale.ROOT);
            if (low.contains("autonavi") || low.contains("amap") || low.contains("gaode")) {
                mapApps.add(pi);
            }
            if (low.contains("appstore") || low.contains("appmarket") || low.contains("appcenter")
                    || low.contains("market") || low.contains("ota") || low.contains("upgrade")
                    || low.contains("update")) {
                if (storeCandidates.size() < 30) storeCandidates.add(pi.packageName);
            }
        }
        sb.append("应用商店/OTA/更新候选包（").append(storeCandidates.size()).append(" 个）：")
                .append(storeCandidates).append('\n');
        sb.append("高德/Amap 相关包（").append(mapApps.size()).append(" 个）\n");
        if (mapApps.isEmpty()) {
            sb.append("未发现 autonavi/amap/gaode 包（可能包名不含这些关键字，需手动 pm list packages 核对）\n");
            log.i("MAP", sb.toString());
            return sb.toString();
        }
        for (int i = 0; i < mapApps.size(); i++) {
            sb.append(inspectMapApp(pm, mapApps.get(i), log));
        }
        log.i("MAP", sb.toString());
        return sb.toString();
    }

    private static String inspectMapApp(PackageManager pm, PackageInfo pi, ProbeLog log) {
        StringBuilder sb = new StringBuilder();
        ApplicationInfo ai = pi.applicationInfo;
        sb.append("【").append(pi.packageName).append("】\n");
        if (ai == null) {
            sb.append("  applicationInfo=null\n");
            return sb.toString();
        }
        sb.append("  versionName=").append(pi.versionName).append(" versionCode=").append(pi.versionCode)
                .append(" minSdk=").append(ai.minSdkVersion).append(" targetSdk=").append(ai.targetSdkVersion).append('\n');
        sb.append("  uid=").append(ai.uid).append(" sharedUserId=").append(pi.sharedUserId).append('\n');
        sb.append("  sourceDir=").append(ai.sourceDir).append('\n');
        sb.append("  dataDir=").append(ai.dataDir).append('\n');
        boolean system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        boolean updated = (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
        boolean persistent = (ai.flags & ApplicationInfo.FLAG_PERSISTENT) != 0;
        boolean privileged = false;
        try {
            java.lang.reflect.Field pf = ApplicationInfo.class.getField("privateFlags");
            Object v = pf.get(ai);
            if (v instanceof Integer) privileged = (((Integer) v).intValue() & 0x8) != 0;
        } catch (Throwable ignored) {
        }
        sb.append("  system=").append(system).append(" updatedSystemApp=").append(updated)
                .append(" privileged=").append(privileged).append(" persistent=").append(persistent).append('\n');
        try {
            sb.append("  installerPackage=").append(pm.getInstallerPackageName(pi.packageName)).append('\n');
        } catch (Throwable t) {
            sb.append("  installerPackage 读取失败：").append(t).append('\n');
        }
        String[] splits = null;
        try {
            java.lang.reflect.Field sf = ApplicationInfo.class.getField("splitSourceDirs");
            Object v = sf.get(ai);
            if (v instanceof String[]) splits = (String[]) v;
        } catch (Throwable ignored) {
        }
        if (splits != null && splits.length > 0) {
            sb.append("  splitSourceDirs=").append(join(splits)).append('\n');
        }
        sb.append("  signatures=");
        if (pi.signatures != null && pi.signatures.length > 0) {
            for (int i = 0; i < pi.signatures.length; i++) {
                if (i > 0) sb.append(", ");
                sb.append(sha256(pi.signatures[i].toByteArray()));
            }
        } else {
            sb.append("无（可能未授予 GET_SIGNATURES 或为 split 包）");
        }
        sb.append('\n');

        String[] req = pi.requestedPermissions;
        int reqCount = req == null ? 0 : req.length;
        int grantedCount = 0;
        List<String> interesting = new ArrayList<String>();
        if (req != null) {
            for (int i = 0; i < req.length; i++) {
                String p = req[i];
                if (p == null) continue;
                boolean granted = pm.checkPermission(p, pi.packageName) == PackageManager.PERMISSION_GRANTED;
                if (granted) grantedCount++;
                String low = p.toLowerCase(Locale.ROOT);
                if (low.contains("ecarx") || low.contains("car") || low.contains("cluster")
                        || low.contains("dim") || low.contains("system") || low.contains("install")
                        || low.contains("secure_settings") || low.contains("device_power")
                        || low.contains("location") || low.contains("phone") || low.contains("bluetooth")
                        || low.contains("network")) {
                    if (interesting.size() < 40) interesting.add(p + "=" + (granted ? "已授" : "未授"));
                }
            }
        }
        sb.append("  权限：请求=").append(reqCount).append(" 授予=").append(grantedCount).append('\n');
        if (!interesting.isEmpty()) {
            sb.append("  关键权限：\n");
            for (int i = 0; i < interesting.size(); i++) {
                sb.append("    ").append(interesting.get(i)).append('\n');
            }
        }

        // 只读扫描内置高德 APK 的 dex 字符串
        ScanResult sr = scanApk(ai.sourceDir, log);
        sb.append("  APK 特征扫描（只读）：dex 数=").append(sr.dexCount);
        if (sr.error != null) sb.append(" 错误=").append(sr.error);
        sb.append('\n');
        for (int i = 0; i < KEYWORDS.length; i++) {
            sb.append("    ").append(KEYWORDS[i]).append('=').append(sr.counts[i]).append('\n');
        }
        boolean dimHit = sr.counts[0] > 0 || sr.counts[1] > 0 || sr.counts[2] > 0;
        sb.append("  判定：内置高德引用 ECARX DIM 接口=")
                .append(dimHit ? "是（命中 diminteraction/DimInteraction/INaviInteraction）"
                        : "未发现（可能走其他通道，或 APK 已预编译为 odex/vdex 无法扫描）").append('\n');
        if (sr.counts[4] > 0 || sr.counts[5] > 0 || sr.counts[6] > 0 || sr.counts[7] > 0) {
            sb.append("  红绿灯字样命中=").append(sr.counts[4] + sr.counts[5] + sr.counts[6] + sr.counts[7])
                    .append("（仅线索，是否支持红绿灯读秒需以版本/功能实测为准）\n");
        }
        return sb.toString();
    }

    private static final class ScanResult {
        int[] counts = new int[KEYWORDS.length];
        int dexCount = 0;
        String error = null;
    }

    private static ScanResult scanApk(String apkPath, ProbeLog log) {
        ScanResult r = new ScanResult();
        if (apkPath == null) {
            r.error = "sourceDir=null";
            return r;
        }
        byte[][] patterns = new byte[KEYWORDS.length][];
        try {
            for (int i = 0; i < KEYWORDS.length; i++) {
                patterns[i] = KEYWORDS[i].getBytes("UTF-8");
            }
        } catch (Throwable t) {
            r.error = "UTF-8 编码失败";
            return r;
        }
        ZipFile zf = null;
        try {
            zf = new ZipFile(apkPath);
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (e == null || e.getName() == null) continue;
                if (!e.getName().endsWith(".dex")) continue;
                r.dexCount++;
                InputStream in = null;
                try {
                    in = zf.getInputStream(e);
                    countStream(in, patterns, r.counts);
                } catch (Throwable t) {
                    if (r.error == null) r.error = "读取 " + e.getName() + " 失败：" + AdaptApiProbe.rootCause(t);
                } finally {
                    if (in != null) {
                        try { in.close(); } catch (Throwable ignored) {}
                    }
                }
            }
            if (r.dexCount == 0) {
                r.error = "APK 内无 .dex（可能已预编译或为 split）";
            }
        } catch (Throwable t) {
            r.error = AdaptApiProbe.rootCause(t);
            log.w("MAP", "扫描 APK 失败：" + r.error);
        } finally {
            if (zf != null) {
                try { zf.close(); } catch (Throwable ignored) {}
            }
        }
        return r;
    }

    private static void countStream(InputStream in, byte[][] pats, int[] counts) throws IOException {
        int maxLen = 1;
        for (int i = 0; i < pats.length; i++) {
            if (pats[i].length > maxLen) maxLen = pats[i].length;
        }
        byte[] carry = new byte[0];
        byte[] buf = new byte[256 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) {
            byte[] data;
            if (carry.length == 0) {
                data = new byte[n];
                System.arraycopy(buf, 0, data, 0, n);
            } else {
                data = new byte[carry.length + n];
                System.arraycopy(carry, 0, data, 0, carry.length);
                System.arraycopy(buf, 0, data, carry.length, n);
            }
            for (int i = 0; i < pats.length; i++) {
                counts[i] += countIn(data, pats[i]);
            }
            int keep = Math.min(maxLen - 1, data.length);
            carry = new byte[keep];
            System.arraycopy(data, data.length - keep, carry, 0, keep);
        }
    }

    private static int countIn(byte[] data, byte[] pat) {
        if (pat.length == 0 || data.length < pat.length) return 0;
        int count = 0;
        int limit = data.length - pat.length;
        byte first = pat[0];
        for (int i = 0; i <= limit; i++) {
            if (data[i] != first) continue;
            boolean ok = true;
            for (int j = 1; j < pat.length; j++) {
                if (data[i + j] != pat[j]) { ok = false; break; }
            }
            if (ok) count++;
        }
        return count;
    }

    private static String sha256(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(data);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < d.length; i++) {
                String h = Integer.toHexString(d[i] & 0xFF);
                if (h.length() == 1) sb.append('0');
                sb.append(h);
            }
            return sb.toString();
        } catch (Throwable t) {
            return "sha256失败";
        }
    }

    private static String join(String[] arr) {
        if (arr == null || arr.length == 0) return "-";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(arr[i]);
        }
        return sb.toString();
    }

    private static long mb(long bytes) {
        return bytes / (1024L * 1024L);
    }

    private static long gb(long bytes) {
        return bytes / (1024L * 1024L * 1024L);
    }
}
