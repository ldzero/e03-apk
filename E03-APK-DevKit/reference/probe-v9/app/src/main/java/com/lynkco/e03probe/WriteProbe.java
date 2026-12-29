package com.lynkco.e03probe;

import android.content.Context;
import android.content.pm.PackageManager;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * v2 受控写入与写入能力面探针。
 *
 * 背景：v1 只读探针已证明「读侧 + 值变化订阅」对普通签名开放，但以下结论仍是 UNKNOWN：
 *   - 普通 APK 调用 setFunctionValue / setCustomizeFunctionValue 是否被 ECarXCarService 放行；
 *   - 驾驶模式自动恢复（写回模式 ID）是否可行；
 *   - 启停防联动（读到 1 写回 0）是否可行；
 *   - 车窗开度数值语义（func=553845504 各 zone 对应哪扇窗、值含义）。
 *
 * 本类分两层：
 *   1) inspectWriteSurface：纯只读，核查权限、方法重载、支持值与当前值，绝不调用 set*；
 *   2) write* 方法：真实写入，必须由调用方（MainActivity 的确认弹窗 / ADB 的 e03_confirm=YES）
 *      显式确认后才执行；本类自身不自动触发、不进入一键全部探测。
 *
 * 写入顺序参考 lynkco-oem-enhancer：
 *   - 驾驶模式：setFunctionValue(func, value) 两参优先，失败降级三参 zone=2 → zone=1；
 *   - 启停：setFunctionValue(func, value) 两参（值只认 0/1）；
 *   - 车窗：setCustomizeFunctionValue(553845504, 816, 0f) 四窗合一，失败降级逐扇 16/32/256/512。
 *
 * 注意：全文件不使用 Java 8 lambda，避免 dx 产出 invokedynamic（Android 10 运行时不支持）。
 */
final class WriteProbe {
    static final int FUNC_DRIVE_MODE = 570491136;
    static final int FUNC_ENGINE_STOP_START = 537002240;
    static final int FUNC_WINDOW_POS = 553845504;
    static final int ZONE_ALL_WINDOWS = 816;
    static final int[] WINDOW_ZONES = new int[]{16, 32, 256, 512};
    static final String[] WINDOW_NAMES = new String[]{"左前", "右前", "左后", "右后"};

    static final int MODE_ECO = 570491137;
    static final int MODE_COMFORT = 570491138;
    static final int MODE_SPORT = 570491139;

    /** 车窗写入默认只操作单扇：右后窗 zone=512（16 左前 / 32 右前 / 256 左后 / 512 右后）。 */
    static final int DEFAULT_WINDOW_ZONE = 512;
    /** 启停守护最大写入次数，防止与 OEM 状态机长时间竞争。 */
    static final int MAX_GUARD_WRITES = 3;

    private static final int UNREADABLE = -999999;

    private WriteProbe() {}

    static String modeName(int id) {
        if (id == MODE_ECO) return "经济";
        if (id == MODE_COMFORT) return "舒适";
        if (id == MODE_SPORT) return "运动";
        return "未知(" + id + ")";
    }

    // ------------------------------------------------------------------ 1. 写入能力面（只读）

    /** 纯只读核查：权限、方法重载、支持值、当前值；不调用任何 set*。 */
    static String inspectWriteSurface(Context ctx, ProbeLog log) {
        log.i("WRITE/SURFACE", "=== 写入能力面只读核查（不调用 setFunctionValue / setCustomizeFunctionValue）===");
        StringBuilder sb = new StringBuilder();
        sb.append("写入能力面核查（只读，未调用任何 set*）\n");

        String pkg = ctx.getPackageName();
        PackageManager pm = ctx.getPackageManager();
        sb.append("调用方：包名=").append(pkg).append(" uid=").append(android.os.Process.myUid()).append('\n');
        String[] perms = new String[]{
                "android.car.permission.CONTROL_CAR_WINDOWS",
                "ecarx.car.permission.CAR_HVAC",
                "com.android.systemui.permission.PLUGIN",
                "android.permission.SYSTEM_ALERT_WINDOW",
                "android.permission.RECEIVE_BOOT_COMPLETED",
                "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"
        };
        for (String p : perms) {
            int r = pm.checkPermission(p, pkg);
            sb.append("  权限 ").append(p).append(" = ")
                    .append(r == PackageManager.PERMISSION_GRANTED ? "已授" : "未授").append('\n');
        }
        try {
            String[] requested = pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS).requestedPermissions;
            sb.append("  Manifest 声明权限数=").append(requested == null ? 0 : requested.length).append('\n');
        } catch (Throwable t) {
            sb.append("  Manifest 权限读取失败：").append(t).append('\n');
        }

        Object fn = AdaptApiProbe.connectFunction(ctx, log);
        if (fn == null) {
            sb.append("ICarFunction 句柄不可用，无法核查方法面\n");
            log.w("WRITE/SURFACE", sb.toString());
            return sb.toString();
        }
        sb.append("ICarFunction 实现类=").append(fn.getClass().getName()).append('\n');

        String[] wanted = new String[]{
                "setFunctionValue", "setCustomizeFunctionValue",
                "getFunctionValue", "getCustomizeFunctionValue",
                "isFunctionSupported", "getSupportedFunctionValue",
                "registerFunctionValueWatcher", "unregisterFunctionValueWatcher"
        };
        List<String> sigs = new ArrayList<String>();
        Method[] methods = fn.getClass().getMethods();
        for (int i = 0; i < methods.length; i++) {
            String name = methods[i].getName();
            boolean hit = false;
            for (int j = 0; j < wanted.length; j++) {
                if (wanted[j].equals(name)) { hit = true; break; }
            }
            if (!hit) continue;
            String sig = name + "(" + paramsToString(methods[i].getParameterTypes()) + ")";
            if (!sigs.contains(sig)) sigs.add(sig);
        }
        sb.append("方法面（").append(sigs.size()).append(" 个重载）：\n");
        for (int i = 0; i < sigs.size(); i++) {
            sb.append("  ").append(sigs.get(i)).append('\n');
        }
        sb.append("  关键重载：setFunctionValue(2参)=").append(hasSig(sigs, "setFunctionValue(int,int)"))
                .append(" setFunctionValue(3参)=").append(hasSig(sigs, "setFunctionValue(int,int,int)"))
                .append(" setCustomizeFunctionValue(int,int,float)=")
                .append(hasSig(sigs, "setCustomizeFunctionValue(int,int,float)")).append('\n');

        int mode = readModeValue(fn);
        int iss = readIssValue(fn);
        Boolean modeSup = AdaptApiProbe.isFunctionSupported(fn, FUNC_DRIVE_MODE, 0);
        Boolean issSup = AdaptApiProbe.isFunctionSupported(fn, FUNC_ENGINE_STOP_START, 0);
        sb.append("驾驶模式当前=").append(mode == UNREADABLE ? "读不到" : (mode + "（" + modeName(mode) + "）"))
                .append(" supported=").append(modeSup).append('\n');
        sb.append("启停当前=").append(iss == UNREADABLE ? "读不到" : String.valueOf(iss))
                .append(" supported=").append(issSup).append('\n');
        sb.append("支持值清单 驾驶模式=").append(supportedValues(fn, FUNC_DRIVE_MODE)).append('\n');
        sb.append("支持值清单 启停=").append(supportedValues(fn, FUNC_ENGINE_STOP_START)).append('\n');
        sb.append("判定：方法是否存在见上；服务端是否放行仍须显式确认后执行受控写入实测")
                .append("（write_drive / write_iss / window_write）");
        log.i("WRITE/SURFACE", sb.toString());
        return sb.toString();
    }

    private static String paramsToString(Class<?>[] types) {
        if (types == null || types.length == 0) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < types.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(types[i].getSimpleName());
        }
        return sb.toString();
    }

    private static boolean hasSig(List<String> sigs, String target) {
        for (int i = 0; i < sigs.size(); i++) {
            if (target.equals(sigs.get(i))) return true;
        }
        return false;
    }

    private static String supportedValues(Object fn, int func) {
        try {
            Method m = AdaptApiProbe.findMethod(fn, "getSupportedFunctionValue", int.class);
            if (m == null) return "(无 getSupportedFunctionValue(int) 方法)";
            Object v = m.invoke(fn, func);
            if (v instanceof int[]) {
                int[] arr = (int[]) v;
                StringBuilder sb = new StringBuilder("[");
                for (int i = 0; i < arr.length; i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(arr[i]);
                }
                return sb.append("]").toString();
            }
            return "返回非 int[]：" + v;
        } catch (Throwable t) {
            return "异常：" + AdaptApiProbe.rootCause(t);
        }
    }

    // ------------------------------------------------------------------ 2. 受控写入实测

    /**
     * 驾驶模式写入实测：写目标模式 → 回读 → 恢复原模式 → 再回读。
     * 无物理风险、可逆；requestedTarget <= 0 时自动选另一个模式。
     */
    static String writeDriveModeTest(Context ctx, ProbeLog log, int requestedTarget) {
        log.i("WRITE/DRIVE", "=== 驾驶模式写入实测（受控：切模式→回读→恢复；已加固前置校验）===");
        Object fn = AdaptApiProbe.connectFunction(ctx, log);
        if (fn == null) return "驾驶模式写入实测：无 ICarFunction 句柄";
        StringBuilder sb = new StringBuilder("驾驶模式写入实测（已显式确认，已加固前置校验）\n");

        // 加固 1：目标值只允许已知三档模式 ID，拒绝 ADB 传入的任意整数
        if (requestedTarget > 0 && !isValidModeId(requestedTarget)) {
            String msg = "拒绝写入：目标值 " + requestedTarget + " 不在允许清单 {570491137/570491138/570491139} 内";
            sb.append(msg).append('\n');
            log.w("WRITE/DRIVE", msg);
            return sb.toString();
        }
        int original = readModeValue(fn);
        sb.append("写前模式=").append(original == UNREADABLE ? "读不到" : (original + "（" + modeName(original) + "）")).append('\n');
        // 加固 2：原模式必须读到且是合法三档之一，否则拒绝写入（不再默认写舒适）
        if (!isValidModeId(original)) {
            String msg = "拒绝写入：原模式读不到或非法（" + original + "），无法保证可恢复，请先排查读值";
            sb.append(msg).append('\n');
            log.w("WRITE/DRIVE", msg);
            return sb.toString();
        }
        int target = requestedTarget > 0 ? requestedTarget : defaultTarget(original);
        if (target == original) {
            String msg = "跳过写入：目标模式与原模式相同（" + original + "），无需切换";
            sb.append(msg).append('\n');
            log.i("WRITE/DRIVE", msg);
            return sb.toString();
        }
        // 加固 3：写入前校验车端声明支持该目标值；支持值清单读不到则记录后继续（以回读为准）
        int supState = supportedValueState(fn, FUNC_DRIVE_MODE, target);
        Boolean supFlag = AdaptApiProbe.isFunctionSupported(fn, FUNC_DRIVE_MODE, 0);
        sb.append("前置校验：目标=").append(target).append("（").append(modeName(target)).append("）")
                .append(" 支持值清单判定=").append(supState == 1 ? "包含" : (supState == 0 ? "不包含" : "不可读"))
                .append(" isFunctionSupported=").append(supFlag).append('\n');
        if (supState == 0 || Boolean.FALSE.equals(supFlag)) {
            String msg = "拒绝写入：车端声明不支持目标值或功能号（supported=" + supFlag + "）";
            sb.append(msg).append('\n');
            log.w("WRITE/DRIVE", msg);
            return sb.toString();
        }
        sb.append("目标=").append(target).append("（").append(modeName(target)).append("）\n");
        log.i("WRITE/DRIVE", "写前模式=" + original + " 目标=" + target);

        final AtomicInteger cb = new AtomicInteger();
        final StringBuilder cbDetail = new StringBuilder();
        Object watcher = registerWatcher(fn, log, cb, cbDetail, new int[]{FUNC_DRIVE_MODE, FUNC_ENGINE_STOP_START});

        String wr = writeInt(fn, FUNC_DRIVE_MODE, target, log, "WRITE/DRIVE");
        sb.append("写入返回：").append(wr).append('\n');
        sleep(2000);
        int after = readModeValue(fn);
        boolean applied = after == target;
        sb.append("回读模式=").append(after == UNREADABLE ? "读不到" : (after + "（" + modeName(after) + "）"))
                .append(" 生效=").append(applied ? "是" : "否").append('\n');

        boolean restored = false;
        if (original != after) {
            String rw = writeInt(fn, FUNC_DRIVE_MODE, original, log, "WRITE/DRIVE");
            sb.append("恢复原模式写入返回：").append(rw).append('\n');
            sleep(1500);
            int restoreAfter = readModeValue(fn);
            restored = restoreAfter == original;
            sb.append("恢复回读=").append(restoreAfter == UNREADABLE ? "读不到" : (restoreAfter + "（" + modeName(restoreAfter) + "）"))
                    .append(" 恢复成功=").append(restored ? "是" : "否").append('\n');
        } else {
            sb.append("恢复：回读已等于原模式，无需恢复\n");
        }

        sleep(500);
        unregisterWatcher(fn, watcher);
        sb.append("期间回调 ").append(cb.get()).append(" 次")
                .append(cbDetail.length() > 0 ? "：\n" + cbDetail : "").append('\n');
        sb.append("判定：普通 APK 驾驶模式写入=").append(verdict(applied, restored, original));
        log.i("WRITE/DRIVE", sb.toString());
        return sb.toString();
    }

    /**
     * 启停关闭写入实测（已加固）：
     *   - 只走两参 setFunctionValue(func, value)（参考项目明确该功能号 zone=0、只认 0/1），不做三参降级；
     *   - 写前要求 isFunctionSupported=true 且支持值清单（若可读）包含 0；
     *   - 若原状态为 1，回读确认关闭后会写回 1 恢复原状。
     */
    static String writeIssOffTest(Context ctx, ProbeLog log) {
        log.i("WRITE/ISS", "=== 启停关闭写入实测（受控：写 0→回读；仅两参；已加固）===");
        Object fn = AdaptApiProbe.connectFunction(ctx, log);
        if (fn == null) return "启停写入实测：无 ICarFunction 句柄";
        StringBuilder sb = new StringBuilder("启停关闭写入实测（已显式确认，已加固前置校验）\n");
        int before = readIssValue(fn);
        sb.append("写前启停=").append(before == UNREADABLE ? "读不到" : String.valueOf(before))
                .append("（0=关闭 1=开启）\n");

        Boolean supFlag = AdaptApiProbe.isFunctionSupported(fn, FUNC_ENGINE_STOP_START, 0);
        int supState = supportedValueState(fn, FUNC_ENGINE_STOP_START, 0);
        sb.append("前置校验：isFunctionSupported=").append(supFlag)
                .append(" 支持值清单含0=").append(supState == 1 ? "是" : (supState == 0 ? "否" : "不可读")).append('\n');
        if (!Boolean.TRUE.equals(supFlag) || supState == 0) {
            String msg = "拒绝写入：车端未声明支持启停功能号或值 0（supported=" + supFlag + "）";
            sb.append(msg).append('\n');
            log.w("WRITE/ISS", msg);
            return sb.toString();
        }

        String wr = writeIntTwoArgOnly(fn, FUNC_ENGINE_STOP_START, 0, log, "WRITE/ISS");
        sb.append("写入返回（两参）：").append(wr).append('\n');
        sleep(1500);
        int after = readIssValue(fn);
        boolean ok = after == 0;
        sb.append("回读启停=").append(after == UNREADABLE ? "读不到" : String.valueOf(after))
                .append(" 已确认关闭=").append(ok ? "是" : "否").append('\n');

        if (ok && before == 1) {
            String rw = writeIntTwoArgOnly(fn, FUNC_ENGINE_STOP_START, 1, log, "WRITE/ISS");
            sb.append("原状态为开启，恢复写入 1 返回=").append(rw).append('\n');
            sleep(1200);
            int restore = readIssValue(fn);
            sb.append("恢复回读启停=").append(restore == UNREADABLE ? "读不到" : String.valueOf(restore))
                    .append(" 恢复成功=").append(restore == 1 ? "是" : "否（可手动开启启停）").append('\n');
        } else if (ok && before != 1) {
            sb.append("原状态非开启，无需恢复（启停保持关闭）\n");
        }
        sb.append("判定：普通 APK 启停写入=").append(ok ? "放行且已确认关闭"
                : (wr.contains("true") ? "指令被收下但回读未确认关闭" : "被拒或未生效（见上返回）"));
        log.i("WRITE/ISS", sb.toString());
        return sb.toString();
    }

    /**
     * 启停防联动守护：持续监听启停，一旦读到 1 就写回 0 并回读确认。
     * 验证「自动启停不随驾驶模式切换变化」的纠正机制。
     */
    static String issGuardTest(Context ctx, ProbeLog log, int seconds) {
        log.i("WRITE/ISS_GUARD", "=== 启停防联动守护 " + seconds + "s（读到 1 即写回 0；已加固）===");
        Object fn = AdaptApiProbe.connectFunction(ctx, log);
        if (fn == null) return "启停守护：无 ICarFunction 句柄";
        StringBuilder sb = new StringBuilder("启停防联动守护 " + seconds + "s（已加固：仅两参、写前校验 supported、最多写 "
                + MAX_GUARD_WRITES + " 次）\n");
        Boolean supFlag = AdaptApiProbe.isFunctionSupported(fn, FUNC_ENGINE_STOP_START, 0);
        int supState = supportedValueState(fn, FUNC_ENGINE_STOP_START, 0);
        sb.append("前置校验：isFunctionSupported=").append(supFlag)
                .append(" 支持值清单含0=").append(supState == 1 ? "是" : (supState == 0 ? "否" : "不可读")).append('\n');
        if (!Boolean.TRUE.equals(supFlag) || supState == 0) {
            String msg = "拒绝执行：车端未声明支持启停功能号或值 0（supported=" + supFlag + "）";
            sb.append(msg);
            log.w("WRITE/ISS_GUARD", msg);
            return sb.toString();
        }
        int initialIss = readIssValue(fn);
        sb.append("初始启停=").append(initialIss == UNREADABLE ? "读不到" : String.valueOf(initialIss)).append('\n');

        final AtomicInteger cb = new AtomicInteger();
        final StringBuilder cbDetail = new StringBuilder();
        Object watcher = registerWatcher(fn, log, cb, cbDetail, new int[]{FUNC_DRIVE_MODE, FUNC_ENGINE_STOP_START});

        long end = System.currentTimeMillis() + seconds * 1000L;
        int polls = 0, modeChanges = 0, issOneSeen = 0, writeTried = 0, writeOk = 0, confirmed = 0;
        int lastMode = UNREADABLE, lastIss = UNREADABLE;
        StringBuilder events = new StringBuilder();
        while (System.currentTimeMillis() < end) {
            int mode = readModeValue(fn);
            int iss = readIssValue(fn);
            polls++;
            if (mode != UNREADABLE && lastMode != UNREADABLE && mode != lastMode) {
                modeChanges++;
                events.append("驾驶模式变化：").append(lastMode).append(" -> ").append(mode)
                        .append("（").append(modeName(mode)).append("）\n");
                log.i("WRITE/ISS_GUARD", "驾驶模式变化：" + lastMode + " -> " + mode);
            }
            if (mode != UNREADABLE) lastMode = mode;
            if (iss == 1) {
                issOneSeen++;
                if (writeTried >= MAX_GUARD_WRITES) {
                    events.append("达到最大写入次数 ").append(MAX_GUARD_WRITES).append("，停止写回，结束守护\n");
                    log.w("WRITE/ISS_GUARD", "达到最大写入次数 " + MAX_GUARD_WRITES + "，停止写回");
                    break;
                }
                writeTried++;
                String wr = writeIntTwoArgOnly(fn, FUNC_ENGINE_STOP_START, 0, log, "WRITE/ISS_GUARD");
                if (wr.contains("true")) writeOk++;
                events.append("启停读到 1 → 写回 0 返回=").append(wr).append('\n');
                sleep(800);
                int back = readIssValue(fn);
                if (back == 0) confirmed++;
                events.append("  写回后回读启停=").append(back).append('\n');
                lastIss = back;
            } else if (iss != UNREADABLE) {
                if (lastIss != UNREADABLE && iss != lastIss) {
                    events.append("启停变化：").append(lastIss).append(" -> ").append(iss).append('\n');
                }
                lastIss = iss;
            }
            sleep(500);
        }
        unregisterWatcher(fn, watcher);
        int finalIss = readIssValue(fn);
        sb.append("轮询=").append(polls).append(" 次，驾驶模式变化=").append(modeChanges).append(" 次\n")
                .append("启停读到 1 次数=").append(issOneSeen).append("，写回尝试=").append(writeTried)
                .append("，写返回 true=").append(writeOk).append("，回读确认 0=").append(confirmed).append(" 次\n")
                .append(events.length() > 0 ? events.toString() : "（期间未读到启停=1；请切换驾驶模式触发联动）\n")
                .append("结束启停=").append(finalIss == UNREADABLE ? "读不到" : String.valueOf(finalIss)).append('\n')
                .append("回调总数=").append(cb.get()).append(cbDetail.length() > 0 ? "\n" + cbDetail : "\n")
                .append("判定：");
        if (issOneSeen == 0) {
            sb.append("未触发（期间启停未变为 1），需在车上切换驾驶模式复测");
        } else if (confirmed == writeTried) {
            sb.append("纠正闭环：启停每次变 1 均被写回 0 并回读确认 → 自动启停不随模式变化可成立");
        } else if (writeOk > 0) {
            sb.append("部分闭环：写回指令被收下但回读未全部确认，需观察是否被再次覆盖");
        } else {
            sb.append("写回被拒或未生效，自动启停纠正不可行");
        }
        if (initialIss == 1 && finalIss == 0) {
            sb.append("；注意：初始为开启，守护后启停保持关闭，如需恢复请手动开启或再写 1");
        }
        log.i("WRITE/ISS_GUARD", sb.toString());
        return sb.toString();
    }

    /**
     * 车窗写入实测（已加固）：
     *   - 默认只写单扇右后窗 zone=512，不再默认四窗同关；仅显式传 zone=816 才四窗合一；
     *   - 不再做「失败后逐扇遍历」的级联写入，单次下发单扇，把风险面限制在一扇窗；
     *   - 支持 dryRun 预演：只校验参数并打印将下发的 func/zone/value，不调用 set*；
     *   - 真实执行仍需调用方二次确认（界面双重弹窗 / ADB e03_confirm=YES）。
     */
    static String windowWriteTest(Context ctx, ProbeLog log, int percent, int zone, boolean dryRun) {
        log.i("WRITE/WINDOW", "=== 车窗写入" + (dryRun ? "预演（dry-run）" : "实测")
                + " percent=" + percent + " zone=" + zone + " ===");
        StringBuilder sb = new StringBuilder("车窗写入" + (dryRun ? "预演（dry-run，不调用 set*）" : "实测（已显式确认）") + "\n");
        if (percent < 0 || percent > 100) {
            String msg = "拒绝：percent=" + percent + " 超出 0..100";
            sb.append(msg).append('\n');
            log.w("WRITE/WINDOW", msg);
            return sb.toString();
        }
        int z = zone <= 0 ? DEFAULT_WINDOW_ZONE : zone;
        if (!isAllowedWindowZone(z)) {
            String msg = "拒绝：zone=" + z + " 不在允许清单 {16/32/256/512/816} 内";
            sb.append(msg).append('\n');
            log.w("WRITE/WINDOW", msg);
            return sb.toString();
        }
        Object fn = AdaptApiProbe.connectFunction(ctx, log);
        if (fn == null) return "车窗写入实测：无 ICarFunction 句柄";
        sb.append("目标：func=").append(FUNC_WINDOW_POS).append(" zone=").append(z)
                .append("（").append(zoneLabel(z)).append("） value=").append(percent)
                .append("%（0=关闭 50=半开 100=全开）\n");
        sb.append("写前四窗浮点值：").append(windowFloats(fn)).append('\n');

        Method m = AdaptApiProbe.findMethod(fn, "setCustomizeFunctionValue", int.class, int.class, float.class);
        if (m == null) {
            sb.append("未找到 setCustomizeFunctionValue(int,int,float) 方法\n");
            log.w("WRITE/WINDOW", sb.toString());
            return sb.toString();
        }
        if (dryRun) {
            sb.append("预演结束：未下发任何写指令；确认无误后再用相同 zone/percent 执行实测\n");
            log.i("WRITE/WINDOW", sb.toString());
            return sb.toString();
        }
        boolean accepted = false;
        try {
            Object r = m.invoke(fn, FUNC_WINDOW_POS, z, Float.valueOf((float) percent));
            sb.append("写入返回=").append(r).append('\n');
            accepted = Boolean.TRUE.equals(r);
        } catch (Throwable t) {
            sb.append("写入异常：").append(AdaptApiProbe.rootCause(t)).append('\n');
        }
        sleep(2000);
        sb.append("写后四窗浮点值：").append(windowFloats(fn)).append('\n');
        sb.append("判定：普通 APK 车窗写入（仅 ").append(zoneLabel(z)).append("）=")
                .append(accepted ? "放行，请以实际车窗动作/回读为准" : "被拒或未生效（见上返回与异常）");
        log.i("WRITE/WINDOW", sb.toString());
        return sb.toString();
    }

    // ------------------------------------------------------------------ 3. 车窗开度语义（只读监听）

    /**
     * 纯只读：监听 func=553845504 等车窗信号的 zone/value 回调，并 500ms 轮询四窗浮点值。
     * 用法：启动后请用语音唤醒助手并开关一次右侧车窗，观察哪个 zone 的值变化。
     */
    static String windowSemanticsWatch(Context ctx, ProbeLog log, int seconds) {
        log.i("WRITE/WIN_SEM", "=== 车窗开度语义只读监听 " + seconds + "s（请期间语音开关右窗）===");
        Object fn = AdaptApiProbe.connectFunction(ctx, log);
        if (fn == null) return "车窗语义监听：无 ICarFunction 句柄";
        final AtomicInteger cb = new AtomicInteger();
        final StringBuilder cbDetail = new StringBuilder();
        Object watcher = registerWatcher(fn, log, cb, cbDetail, new int[]{
                FUNC_WINDOW_POS, 553844992, 553845760, 553779456, 553779968});
        String init = windowFloats(fn);
        String initInt = windowInts(fn);
        log.i("WRITE/WIN_SEM", "初始四窗浮点：" + init + " 整型：" + initInt);

        long end = System.currentTimeMillis() + seconds * 1000L;
        int polls = 0, floatChanges = 0;
        String last = init;
        StringBuilder changes = new StringBuilder();
        while (System.currentTimeMillis() < end) {
            polls++;
            String cur = windowFloats(fn);
            if (!cur.equals(last)) {
                floatChanges++;
                String line = "四窗浮点变化：" + last + " -> " + cur;
                changes.append(line).append('\n');
                log.i("WRITE/WIN_SEM", line);
                last = cur;
            }
            sleep(500);
        }
        unregisterWatcher(fn, watcher);
        String fin = windowFloats(fn);
        String finInt = windowInts(fn);
        StringBuilder sb = new StringBuilder("车窗开度语义只读监听 " + seconds + "s\n")
                .append("初始浮点：").append(init).append('\n')
                .append("初始整型：").append(initInt).append('\n')
                .append("结束浮点：").append(fin).append('\n')
                .append("结束整型：").append(finInt).append('\n')
                .append("轮询=").append(polls).append(" 次，浮点变化=").append(floatChanges).append(" 次\n")
                .append(changes.length() > 0 ? changes.toString() : "（轮询未见浮点变化；若期间语音开关过右窗，请以回调记录为准）\n")
                .append("车窗相关回调 ").append(cb.get()).append(" 次")
                .append(cbDetail.length() > 0 ? "：\n" + cbDetail : "（无）\n")
                .append("判定：对比语音开关右窗时刻的 zone/value，即可定死右侧车窗对应 zone 与开度语义");
        log.i("WRITE/WIN_SEM", sb.toString());
        return sb.toString();
    }

    // ------------------------------------------------------------------ 反射与写入工具

    private static int defaultTarget(int original) {
        if (original == MODE_COMFORT) return MODE_SPORT;
        if (original == MODE_SPORT) return MODE_COMFORT;
        return MODE_COMFORT;
    }

    private static boolean isValidModeId(int id) {
        return id == MODE_ECO || id == MODE_COMFORT || id == MODE_SPORT;
    }

    private static boolean isAllowedWindowZone(int z) {
        if (z == ZONE_ALL_WINDOWS) return true;
        for (int i = 0; i < WINDOW_ZONES.length; i++) {
            if (WINDOW_ZONES[i] == z) return true;
        }
        return false;
    }

    private static String zoneLabel(int z) {
        if (z == ZONE_ALL_WINDOWS) return "四窗合一（高风控，不推荐）";
        for (int i = 0; i < WINDOW_ZONES.length; i++) {
            if (WINDOW_ZONES[i] == z) return WINDOW_NAMES[i] + "窗";
        }
        return "未知 zone=" + z;
    }

    /** 读 getSupportedFunctionValue(func)：返回 int[] 或 null（方法不存在/异常/非 int[]）。 */
    private static int[] supportedInts(Object fn, int func) {
        try {
            Method m = AdaptApiProbe.findMethod(fn, "getSupportedFunctionValue", int.class);
            if (m == null) return null;
            Object v = m.invoke(fn, func);
            if (v instanceof int[]) return (int[]) v;
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 目标值是否在车端声明的支持值清单内：1=包含，0=明确不包含，-1=清单不可读（未知）。 */
    private static int supportedValueState(Object fn, int func, int value) {
        int[] arr = supportedInts(fn, func);
        if (arr == null) return -1;
        for (int i = 0; i < arr.length; i++) {
            if (arr[i] == value) return 1;
        }
        return 0;
    }

    /**
     * 仅两参 setFunctionValue(func, value)：用于启停（参考项目明确该功能号 zone=0、只认 0/1），
     * 不做三参 zone 降级，避免向未知 zone 写入。
     */
    private static String writeIntTwoArgOnly(Object fn, int func, int value, ProbeLog log, String tag) {
        Method m2 = AdaptApiProbe.findMethod(fn, "setFunctionValue", int.class, int.class);
        if (m2 == null) {
            log.w(tag, "写入 func=" + func + " value=" + value + " → 无两参 setFunctionValue(int,int) 重载");
            return "无两参重载";
        }
        String r = invokeBoolDesc(m2, fn, new Object[]{Integer.valueOf(func), Integer.valueOf(value)});
        log.i(tag, "写入 func=" + func + " value=" + value + " → 两参 返回=" + r);
        return "两参 返回=" + r;
    }

    private static int readModeValue(Object fn) {
        Integer v = AdaptApiProbe.readInt(fn, FUNC_DRIVE_MODE, -1);
        if (v == null) v = AdaptApiProbe.readInt(fn, FUNC_DRIVE_MODE, 0);
        if (v == null) v = AdaptApiProbe.readInt(fn, FUNC_DRIVE_MODE, 2);
        return v == null ? UNREADABLE : v.intValue();
    }

    private static int readIssValue(Object fn) {
        Integer v = AdaptApiProbe.readInt(fn, FUNC_ENGINE_STOP_START, -1);
        if (v == null) v = AdaptApiProbe.readInt(fn, FUNC_ENGINE_STOP_START, 0);
        return v == null ? UNREADABLE : v.intValue();
    }

    private static String windowFloats(Object fn) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < WINDOW_ZONES.length; i++) {
            if (i > 0) sb.append(' ');
            Float f = AdaptApiProbe.readFloat(fn, FUNC_WINDOW_POS, WINDOW_ZONES[i]);
            sb.append(WINDOW_NAMES[i]).append('=').append(f == null ? "null" : String.valueOf(f));
        }
        return sb.toString();
    }

    private static String windowInts(Object fn) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < WINDOW_ZONES.length; i++) {
            if (i > 0) sb.append(' ');
            Integer v = AdaptApiProbe.readInt(fn, FUNC_WINDOW_POS, WINDOW_ZONES[i]);
            sb.append(WINDOW_NAMES[i]).append('=').append(v == null ? "null" : String.valueOf(v));
        }
        return sb.toString();
    }

    /**
     * 写整型功能号：两参 setFunctionValue(func, value) 优先；失败降级三参 zone=2 → zone=1。
     * 返回形如「两参 返回=true」或「两参 返回=false；三参 zone=2 返回=true」。
     */
    private static String writeInt(Object fn, int func, int value, ProbeLog log, String tag) {
        StringBuilder sb = new StringBuilder();
        Method m2 = AdaptApiProbe.findMethod(fn, "setFunctionValue", int.class, int.class);
        Method m3 = AdaptApiProbe.findMethod(fn, "setFunctionValue", int.class, int.class, int.class);
        boolean ok = false;
        if (m2 != null) {
            String r = invokeBoolDesc(m2, fn, new Object[]{Integer.valueOf(func), Integer.valueOf(value)});
            sb.append("两参 返回=").append(r);
            ok = "true".equals(r);
        } else {
            sb.append("两参 无此重载");
        }
        if (!ok && m3 != null) {
            int[] zones = new int[]{2, 1};
            for (int i = 0; i < zones.length; i++) {
                String r = invokeBoolDesc(m3, fn, new Object[]{
                        Integer.valueOf(func), Integer.valueOf(zones[i]), Integer.valueOf(value)});
                sb.append("；三参 zone=").append(zones[i]).append(" 返回=").append(r);
                if ("true".equals(r)) { ok = true; break; }
            }
        }
        String out = sb.toString();
        log.i(tag, "写入 func=" + func + " value=" + value + " → " + out);
        return out;
    }

    private static String invokeBoolDesc(Method m, Object target, Object[] args) {
        try {
            Object r = m.invoke(target, args);
            return String.valueOf(r);
        } catch (Throwable t) {
            return "异常(" + AdaptApiProbe.rootCause(t) + ")";
        }
    }

    private static String verdict(boolean applied, boolean restored, int original) {
        if (applied && (original == UNREADABLE || restored)) return "放行（写入生效，已恢复原模式）";
        if (applied) return "放行（写入生效，但恢复原模式未确认）";
        return "被拒或未生效（见上写入返回与回读）";
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static Object registerWatcher(Object fn, final ProbeLog log, final AtomicInteger cb,
                                          final StringBuilder detail, final int[] watchFuncs) {
        try {
            Class<?> wc = Class.forName(AdaptApiProbe.CLS_VALUE_WATCHER);
            InvocationHandler h = new InvocationHandler() {
                @Override public Object invoke(Object proxy, Method method, Object[] args) {
                    String name = method.getName();
                    if ("onFunctionValueChanged".equals(name)) {
                        int func = args != null && args.length > 0 && args[0] instanceof Integer
                                ? ((Integer) args[0]).intValue() : -1;
                        int zone = args != null && args.length > 1 && args[1] instanceof Integer
                                ? ((Integer) args[1]).intValue() : -1;
                        int value = args != null && args.length > 2 && args[2] instanceof Integer
                                ? ((Integer) args[2]).intValue() : -1;
                        cb.incrementAndGet();
                        if (hitFunc(watchFuncs, func)) {
                            String line = "onFunctionValueChanged func=" + func + " zone=" + zone + " value=" + value;
                            detail.append(line).append('\n');
                            if (log != null) log.i("WRITE/CB", line);
                        }
                    } else if ("onCustomizeFunctionValueChanged".equals(name)) {
                        int func = args != null && args.length > 0 && args[0] instanceof Integer
                                ? ((Integer) args[0]).intValue() : -1;
                        int zone = args != null && args.length > 1 && args[1] instanceof Integer
                                ? ((Integer) args[1]).intValue() : -1;
                        float value = args != null && args.length > 2 && args[2] instanceof Float
                                ? ((Float) args[2]).floatValue() : -1f;
                        cb.incrementAndGet();
                        if (hitFunc(watchFuncs, func)) {
                            String line = "onCustomizeFunctionValueChanged func=" + func
                                    + " zone=" + zone + " value=" + value;
                            detail.append(line).append('\n');
                            if (log != null) log.i("WRITE/CB", line);
                        }
                    }
                    if ("hashCode".equals(name)) return Integer.valueOf(System.identityHashCode(proxy));
                    if ("equals".equals(name)) return Boolean.valueOf(proxy == (args == null ? null : args[0]));
                    if ("toString".equals(name)) return "ProbeWriteWatcher";
                    return null;
                }
            };
            Object watcher = Proxy.newProxyInstance(wc.getClassLoader(), new Class<?>[]{wc}, h);
            Method reg = AdaptApiProbe.findMethod(fn, "registerFunctionValueWatcher", wc);
            if (reg != null) {
                reg.invoke(fn, watcher);
                return watcher;
            }
        } catch (Throwable t) {
            if (log != null) log.w("WRITE", "注册值变化监听失败：" + AdaptApiProbe.rootCause(t));
        }
        return null;
    }

    private static boolean hitFunc(int[] funcs, int func) {
        if (funcs == null) return false;
        for (int i = 0; i < funcs.length; i++) {
            if (funcs[i] == func) return true;
        }
        return false;
    }

    private static void unregisterWatcher(Object fn, Object watcher) {
        if (fn == null || watcher == null) return;
        try {
            Class<?> wc = Class.forName(AdaptApiProbe.CLS_VALUE_WATCHER);
            Method unreg = AdaptApiProbe.findMethod(fn, "unregisterFunctionValueWatcher", wc);
            if (unreg != null) unreg.invoke(fn, watcher);
        } catch (Throwable ignored) {
        }
    }
}
