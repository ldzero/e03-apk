package com.lynkco.e03probe;

import android.content.Context;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 车窗只读探针 + 车辆运行状态原始数据探针。
 *
 * 严格只读：不调用 setFunctionValue，不写任何车控；
 * 「车窗远程控制」在此仅探测功能号、浮点通道、zone 与当前开闭状态，
 * 写能力需本探针通过后另做小范围写验证。
 */
final class VehicleDataProbe {
    private static final int BCM_WINDOW_POS_FALLBACK = 553845504;
    private static final int BCM_DOOR_POS_FALLBACK = 553779968;
    private static final int BCM_DOOR_FALLBACK = 553779456;
    private static final int[] WINDOW_ZONES_FALLBACK = new int[]{16, 32, 256, 512};
    private static final String[] WINDOW_NAMES = new String[]{"左前", "右前", "左后", "右后"};
    private static final String[] WINDOW_ZONE_NAMES = new String[]{
            "WINDOW_ROW_1_LEFT", "WINDOW_ROW_1_RIGHT", "WINDOW_ROW_2_LEFT", "WINDOW_ROW_2_RIGHT"};

    private VehicleDataProbe() {}

    /** 车窗只读探测：整型通道 + 浮点通道 + 逐窗 zone 与原始值。 */
    static String probeWindows(Context ctx, ProbeLog log) {
        log.i("VEH", "=== 车窗只读探测（不写 setFunctionValue）===");
        Object fn = ensureFn(ctx, log);
        if (fn == null) return "车窗探测：无 ICarFunction 句柄";

        Integer funcByName = AdaptApiProbe.resolveConst("BCM_FUNC_WINDOW_POS", null);
        Integer funcWindow = AdaptApiProbe.resolveConst("BCM_FUNC_WINDOW", null);
        int func = funcByName != null ? funcByName : BCM_WINDOW_POS_FALLBACK;
        StringBuilder sb = new StringBuilder();
        sb.append("功能号 BCM_FUNC_WINDOW_POS=").append(func)
                .append(funcByName != null ? "（按名解析）" : "（兜底值）")
                .append(" | BCM_FUNC_WINDOW=").append(funcWindow == null ? "解析不到" : funcWindow)
                .append('\n');
        log.i("VEH", sb.toString().trim());

        for (int i = 0; i < 4; i++) {
            Integer zoneConst = AdaptApiProbe.resolveConst(WINDOW_ZONE_NAMES[i], null);
            int zone = zoneConst != null ? zoneConst : WINDOW_ZONES_FALLBACK[i];
            Integer intVal = AdaptApiProbe.readInt(fn, func, zone);
            Float floatVal = AdaptApiProbe.readFloat(fn, func, zone);
            Boolean sup = AdaptApiProbe.isFunctionSupported(fn, func, zone);
            float v = floatVal != null ? floatVal : (intVal != null ? intVal : -1f);
            String state = (v < 0 || Boolean.FALSE.equals(sup)) ? "读不出"
                    : (v == 0f ? "关" : "开");
            sb.append("  ").append(WINDOW_NAMES[i]).append(" zone=").append(zone)
                    .append(" int=").append(intVal)
                    .append(" float=").append(floatVal)
                    .append(" supported=").append(sup)
                    .append(" → ").append(state).append('\n');
            log.i("VEH/WIN", WINDOW_NAMES[i] + " zone=" + zone + " int=" + intVal
                    + " float=" + floatVal + " supported=" + sup + " → " + state);
        }
        sb.append("口径：raw<0 或 supported=false 视为读不出；0=关，>0=开\n");
        sb.append("结论：浮点通道能逐窗读出即具备「远程车窗状态读取」条件；写入能力留待单独验证");
        return sb.toString();
    }

    /** 车辆运行状态原始数据：ISensor + ICarFunction 原始功能号 + car_service 属性通道。 */
    static String probeRawSignals(Context ctx, ProbeLog log) {
        log.i("VEH", "=== 车辆运行状态原始数据探测 ===");
        Object fn = ensureFn(ctx, log);
        StringBuilder sb = new StringBuilder();
        if (fn == null) {
            sb.append("ICarFunction 句柄不可用，跳过功能号原始值表\n");
        } else {
            sb.append("--- ICarFunction 原始功能号 ---\n");
            Map<Integer, String> funcs = new LinkedHashMap<>();
            funcs.put(AdaptApiProbe.FUNC_DRIVE_MODE_SELECT, "驾驶模式");
            funcs.put(AdaptApiProbe.FUNC_ENGINE_STOP_START, "发动机启停");
            funcs.put(AdaptApiProbe.resolveConst("BCM_FUNC_WINDOW_POS", BCM_WINDOW_POS_FALLBACK),
                    "车窗位置(BCM_FUNC_WINDOW_POS)");
            funcs.put(AdaptApiProbe.resolveConst("BCM_FUNC_DOOR_POS", BCM_DOOR_POS_FALLBACK),
                    "车门位置(BCM_FUNC_DOOR_POS)");
            funcs.put(AdaptApiProbe.resolveConst("BCM_FUNC_DOOR", BCM_DOOR_FALLBACK),
                    "车门开合(BCM_FUNC_DOOR)");
            funcs.put(0x10010100, "空调电源");
            funcs.put(0x10020100, "风量");
            funcs.put(0x10060100, "空调温度");
            funcs.put(0x23030100, "360 环影");
            for (Map.Entry<Integer, String> e : funcs.entrySet()) {
                int f = e.getKey();
                Integer v0 = AdaptApiProbe.readInt(fn, f, 0);
                Integer v1 = AdaptApiProbe.readInt(fn, f, 1);
                Boolean sup = AdaptApiProbe.isFunctionSupported(fn, f, 0);
                String line = "  " + e.getValue() + " func=" + f
                        + " raw(zone0)=" + v0 + " raw(zone1)=" + v1 + " supported=" + sup;
                sb.append(line).append('\n');
                log.i("VEH/RAW", line);
            }
        }

        sb.append("--- ISensor 原始传感器 ---\n");
        Object sensor = resolveSensor(ctx, log);
        if (sensor == null) {
            sb.append("  ISensor 句柄不可用\n");
        } else {
            int[] ids = new int[]{1050368, 1050624, 1050112, 1051392, 4211456};
            String[] names = new String[]{"总里程(km)", "续航(km)", "油量(原始)", "环温(℃)", "潜在续航"};
            for (int i = 0; i < ids.length; i++) {
                Float latest = invokeSensorFloat(sensor, "getSensorLatestValue", ids[i]);
                Boolean sup = invokeSensorBool(sensor, "isSensorSupported", ids[i]);
                String line = "  " + names[i] + " id=" + ids[i]
                        + " latest=" + latest + " supported=" + sup;
                sb.append(line).append('\n');
                log.i("VEH/SENSOR", line);
            }
            sb.append(probeSensorListener(sensor, ids, log)).append('\n');
        }

        sb.append("--- car_service 属性通道 ---\n");
        sb.append(probeCarService(log)).append('\n');
        return sb.toString();
    }

    private static Object ensureFn(Context ctx, ProbeLog log) {
        Object fn = AdaptApiProbe.sFn;
        if (fn != null) return fn;
        Object car = AdaptApiProbe.sCar;
        if (car == null) {
            try {
                car = Class.forName(AdaptApiProbe.CLS_CAR)
                        .getMethod("create", Context.class).invoke(null, ctx);
                AdaptApiProbe.sCar = car;
            } catch (Throwable t) {
                log.w("VEH", "Car.create 失败：" + AdaptApiProbe.rootCause(t));
                return null;
            }
        }
        fn = AdaptApiProbe.resolveCarFunction(car);
        AdaptApiProbe.sFn = fn;
        if (fn == null) log.w("VEH", "ICarFunction 句柄不可用");
        return fn;
    }

    private static Object resolveSensor(Context ctx, ProbeLog log) {
        Object car = AdaptApiProbe.sCar;
        if (car == null) return null;
        Object iCar = AdaptApiProbe.getICar(car);
        if (iCar == null) {
            log.w("VEH", "getICar() 返回 null，无法取 ISensor");
            return null;
        }
        Method m = AdaptApiProbe.findMethod(iCar, "getSensorManager");
        if (m == null) {
            log.w("VEH", "ICar 无 getSensorManager()");
            return null;
        }
        try {
            Object sensor = m.invoke(iCar);
            log.i("VEH", "getSensorManager()=" + (sensor == null ? "null" : sensor.getClass().getName()));
            return sensor;
        } catch (Throwable t) {
            log.w("VEH", "getSensorManager() 异常：" + t);
            return null;
        }
    }

    private static Float invokeSensorFloat(Object sensor, String name, int id) {
        Method m = AdaptApiProbe.findMethod(sensor, name, int.class);
        if (m == null) return null;
        try {
            Object v = m.invoke(sensor, id);
            if (v instanceof Float) return (Float) v;
            if (v instanceof Number) return ((Number) v).floatValue();
            return null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Boolean invokeSensorBool(Object sensor, String name, int id) {
        Method m = AdaptApiProbe.findMethod(sensor, name, int.class);
        if (m == null) return null;
        try {
            Object v = m.invoke(sensor, id);
            if (v instanceof Boolean) return (Boolean) v;
            return AdaptApiProbe.statusToBool(v);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 被动订阅 ISensor 变化回调 5 秒，验证原始信号能否实时推送。 */
    private static String probeSensorListener(Object sensor, int[] ids, final ProbeLog log) {
        Method reg = AdaptApiProbe.findMethod(sensor, "registerListener", 2);
        if (reg == null) return "  ISensor 无 registerListener(listener, id)";
        Class<?> iface = reg.getParameterTypes()[0];
        if (!iface.isInterface()) return "  ISensor 监听参数非接口，无法代理";
        final AtomicInteger callbacks = new AtomicInteger();
        InvocationHandler handler = new InvocationHandler() {
            @Override public Object invoke(Object proxy, Method method, Object[] args) {
                String n = method.getName();
                if ("onSensorValueChanged".equals(n) || "onSensorEventChanged".equals(n)
                        || "onSensorSupportChanged".equals(n)) {
                    int id = args != null && args.length > 0 && args[0] instanceof Integer ? (Integer) args[0] : -1;
                    callbacks.incrementAndGet();
                    log.i("VEH/SENSOR/CB", n + " id=" + id + " args=" + argsToString(args));
                    return null;
                }
                if ("hashCode".equals(n)) return System.identityHashCode(proxy);
                if ("equals".equals(n)) return proxy == (args == null ? null : args[0]);
                if ("toString".equals(n)) return "ProbeSensorListener";
                return null;
            }
        };
        Object listener;
        try {
            listener = Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[]{iface}, handler);
        } catch (Throwable t) {
            return "  ISensor 代理创建失败：" + t;
        }
        int ok = 0;
        for (int id : ids) {
            try {
                Object r = reg.invoke(sensor, listener, id);
                if (!Boolean.FALSE.equals(r)) ok++;
            } catch (Throwable ignored) {
            }
        }
        try {
            Thread.sleep(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        Method unreg = AdaptApiProbe.findMethod(sensor, "unregisterListener", 1);
        if (unreg != null) {
            try {
                unreg.invoke(sensor, listener);
            } catch (Throwable ignored) {
            }
        }
        return "  ISensor 监听注册成功 " + ok + "/" + ids.length + "，5 秒内回调 " + callbacks.get() + " 次";
    }

    private static String argsToString(Object[] args) {
        if (args == null) return "";
        StringBuilder sb = new StringBuilder();
        for (Object a : args) sb.append(String.valueOf(a)).append(' ');
        return sb.toString().trim();
    }

    /** 只读检查 car_service / property 服务是否可拿 binder。 */
    private static String probeCarService(ProbeLog log) {
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            Method get = sm.getMethod("getService", String.class);
            Object cs = get.invoke(null, "car_service");
            if (cs == null) {
                log.w("VEH", "car_service binder 不存在");
                return "  car_service：不存在";
            }
            log.i("VEH", "car_service binder=" + cs.getClass().getName());
            Method getService = AdaptApiProbe.findMethod(cs, "getService", String.class);
            String prop = "未知";
            if (getService != null) {
                try {
                    Object p = getService.invoke(cs, "property");
                    prop = p == null ? "null" : p.getClass().getName();
                } catch (Throwable t) {
                    prop = "异常 " + t.getClass().getSimpleName();
                }
            }
            return "  car_service：可用，property 服务=" + prop;
        } catch (Throwable t) {
            log.w("VEH", "car_service 检查失败：" + t);
            return "  car_service：不可用（" + t.getClass().getSimpleName() + "）";
        }
    }
}
