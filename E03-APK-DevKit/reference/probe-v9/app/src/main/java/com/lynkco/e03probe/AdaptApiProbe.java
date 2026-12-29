package com.lynkco.e03probe;

import android.content.Context;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * ECARX AdaptAPI 只读探针与通用反射工具。
 *
 * 口径与 lynkco-oem-enhancer 的 AdaptapiGateway / IssControl / DriveModeSwitch 一致：
 * - Car.create(context) -> registerConnectWatcher -> connect() -> getICarFunction()
 * - 驾驶模式 570491136（zone 0/2），启停 537002240（zone 0）
 * - 值变化监听：ICarFunction$IFunctionValueWatcher + registerFunctionValueWatcher
 * - 只做读取与被动订阅，绝不调用 setFunctionValue
 */
final class AdaptApiProbe {
    static final String CLS_CAR = "com.ecarx.xui.adaptapi.car.Car";
    static final String CLS_ICAR_FUNCTION = "com.ecarx.xui.adaptapi.car.base.ICarFunction";
    static final String CLS_CONNECT_WATCHER = "com.ecarx.xui.adaptapi.binder.IConnectable$IConnectWatcher";
    static final String CLS_VALUE_WATCHER = "com.ecarx.xui.adaptapi.car.base.ICarFunction$IFunctionValueWatcher";

    static final int FUNC_DRIVE_MODE_SELECT = 570491136;
    static final int FUNC_ENGINE_STOP_START = 537002240;

    static volatile Object sCar;
    static volatile Object sFn;

    private AdaptApiProbe() {}

    /** 展开反射异常的根因链，用于区分权限拒绝、服务未就绪与类缺失。 */
    static String rootCause(Throwable t) {
        StringBuilder sb = new StringBuilder();
        Throwable cur = t;
        int depth = 0;
        while (cur != null && depth < 6) {
            if (depth > 0) sb.append(" <- ");
            sb.append(cur.getClass().getSimpleName()).append(": ").append(cur.getMessage());
            Throwable next = cur.getCause();
            cur = (next == cur) ? null : next;
            depth++;
        }
        return sb.toString();
    }

    static String run(Context ctx, final ProbeLog log) {
        log.i("ADAPT", "=== 开始 AdaptAPI 只读探测（不写任何车控功能号）===");
        StringBuilder summary = new StringBuilder();

        try {
            Class.forName(CLS_ICAR_FUNCTION);
            log.i("ADAPT", "ICarFunction 类可见：是");
        } catch (Throwable t) {
            String msg = "ICarFunction 类不可见：" + t;
            log.w("ADAPT", msg);
            return "失败：" + msg;
        }

        Object car = null;
        try {
            Class<?> carClass = Class.forName(CLS_CAR);
            car = carClass.getMethod("create", Context.class).invoke(null, ctx);
            sCar = car;
            log.i("ADAPT", "Car.create() = " + (car == null ? "null" : car.getClass().getName()));
        } catch (Throwable t) {
            log.w("ADAPT", "Car.create() 失败：" + rootCause(t));
            return "失败：Car.create 调用异常：" + rootCause(t);
        }
        if (car == null) return "失败：Car.create 返回 null";

        try {
            Class<?> watcherClass = Class.forName(CLS_CONNECT_WATCHER);
            InvocationHandler handler = new InvocationHandler() {
                @Override public Object invoke(Object proxy, Method method, Object[] args) {
                    StringBuilder a = new StringBuilder();
                    if (args != null) {
                        for (Object o : args) a.append(String.valueOf(o)).append(' ');
                    }
                    log.i("ADAPT", "连接回调 " + method.getName() + "(" + a.toString().trim() + ")");
                    Class<?> rt = method.getReturnType();
                    if (rt == boolean.class) return true;
                    if (rt == int.class || rt == long.class || rt == short.class || rt == byte.class) return 0;
                    return null;
                }
            };
            Object watcher = Proxy.newProxyInstance(
                    watcherClass.getClassLoader(), new Class<?>[]{watcherClass}, handler);
            Method reg = findMethod(car, "registerConnectWatcher", watcherClass);
            if (reg != null) {
                reg.invoke(car, watcher);
                log.i("ADAPT", "registerConnectWatcher 成功");
            } else {
                log.w("ADAPT", "未找到 registerConnectWatcher，继续尝试 connect()");
            }
        } catch (Throwable t) {
            log.w("ADAPT", "注册连接监听失败（不影响后续读取）：" + t);
        }

        try {
            Method connect = findMethod(car, "connect");
            if (connect != null) {
                connect.invoke(car);
                log.i("ADAPT", "connect() 调用完成");
            } else {
                log.w("ADAPT", "未找到 connect()");
            }
        } catch (Throwable t) {
            log.w("ADAPT", "connect() 异常：" + t);
        }

        Object fn = null;
        for (int i = 0; i < 20; i++) {
            fn = resolveCarFunction(car);
            if (fn != null) break;
            try {
                Thread.sleep(300);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        sFn = fn;
        if (fn == null) {
            String msg = "拿不到 ICarFunction 句柄（服务未连接或当前应用无权限）";
            log.w("ADAPT", msg);
            return "失败：" + msg;
        }
        log.i("ADAPT", "ICarFunction 句柄就绪：" + fn.getClass().getName());

        // 驾驶模式：先一参，再 zone=0 / zone=2
        probeFunc(log, summary, "驾驶模式", FUNC_DRIVE_MODE_SELECT, new int[]{0, 2}, fn);
        // 启停：zone=0
        probeFunc(log, summary, "自动关启停", FUNC_ENGINE_STOP_START, new int[]{0}, fn);

        // P0 新增：启停信号 10 秒稳定性采样
        summary.append(sampleIssStability(log, fn, 10_000, 500)).append('\n');
        // P0 新增：值变化监听注册（驾驶模式记忆的硬前提）
        summary.append(probeChangeListener(log, fn, 6_000)).append('\n');

        log.i("ADAPT", "=== AdaptAPI 只读探测结束 ===");
        return summary.toString();
    }

    /** P0：启停信号 10 秒稳定性采样，识别「信号缺失默认 1」与抖动。 */
    static String sampleIssStability(ProbeLog log, Object fn, long durationMs, long intervalMs) {
        log.i("ADAPT", "=== 启停信号稳定性采样 " + durationMs + "ms / " + intervalMs + "ms ===");
        if (fn == null) return "启停稳定性采样：无 ICarFunction 句柄";
        Map<String, Integer> valueDist = new LinkedHashMap<>();
        int supportedTrue = 0, supportedFalse = 0, supportedNull = 0, samples = 0;
        long end = System.currentTimeMillis() + durationMs;
        while (System.currentTimeMillis() < end) {
            Integer v1 = readInt(fn, FUNC_ENGINE_STOP_START, -1);
            Integer v0 = v1 != null ? v1 : readInt(fn, FUNC_ENGINE_STOP_START, 0);
            Boolean sup = isFunctionSupported(fn, FUNC_ENGINE_STOP_START, 0);
            String key = String.valueOf(v0) + " / supported=" + sup;
            valueDist.put(key, (valueDist.containsKey(key) ? valueDist.get(key) : 0) + 1);
            if (Boolean.TRUE.equals(sup)) supportedTrue++;
            else if (Boolean.FALSE.equals(sup)) supportedFalse++;
            else supportedNull++;
            samples++;
            try {
                Thread.sleep(intervalMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        StringBuilder sb = new StringBuilder("启停稳定性采样（" + samples + " 次）：");
        for (Map.Entry<String, Integer> e : valueDist.entrySet()) {
            sb.append('\n').append("  raw/supported=").append(e.getKey()).append(" × ").append(e.getValue());
        }
        sb.append("\n  支持判定：true=").append(supportedTrue)
                .append(" false=").append(supportedFalse)
                .append(" 未知=").append(supportedNull);
        sb.append(valueDist.size() > 1 ? "\n  结论：信号有变化" : "\n  结论：采样期间恒定（未在车上操作时属正常）");
        log.i("ADAPT", sb.toString());
        return sb.toString();
    }

    /** P0：注册 ICarFunction$IFunctionValueWatcher，验证驾驶模式记忆能否实时感知变化。 */
    static String probeChangeListener(final ProbeLog log, Object fn, long waitMs) {
        log.i("ADAPT", "=== 值变化监听注册探测（被动订阅，非写操作）===");
        if (fn == null) return "值变化监听：无 ICarFunction 句柄";
        String watcherClsName = CLS_VALUE_WATCHER;
        Class<?> watcherClass;
        try {
            watcherClass = Class.forName(watcherClsName);
        } catch (Throwable t) {
            String s = "值变化监听：IFunctionValueWatcher 类不可见（" + t.getClass().getSimpleName() + "）";
            log.w("ADAPT", s);
            return s;
        }
        final AtomicInteger intCb = new AtomicInteger();
        final AtomicInteger floatCb = new AtomicInteger();
        final Object[] last = new Object[4];
        InvocationHandler handler = new InvocationHandler() {
            @Override public Object invoke(Object proxy, Method method, Object[] args) {
                String name = method.getName();
            if ("onFunctionValueChanged".equals(name)) {
                intCb.incrementAndGet();
                int func = args != null && args.length > 0 && args[0] instanceof Integer ? (Integer) args[0] : -1;
                int zone = args != null && args.length > 1 && args[1] instanceof Integer ? (Integer) args[1] : -1;
                int value = args != null && args.length > 2 && args[2] instanceof Integer ? (Integer) args[2] : -1;
                last[0] = func; last[1] = zone; last[2] = value;
                log.i("ADAPT/CB", "onFunctionValueChanged func=" + func + " zone=" + zone + " value=" + value);
                return null;
            }
            if ("onCustomizeFunctionValueChanged".equals(name)) {
                floatCb.incrementAndGet();
                int func = args != null && args.length > 0 && args[0] instanceof Integer ? (Integer) args[0] : -1;
                log.i("ADAPT/CB", "onCustomizeFunctionValueChanged func=" + func);
                return null;
            }
            if ("hashCode".equals(name)) return System.identityHashCode(proxy);
            if ("equals".equals(name)) return proxy == (args == null ? null : args[0]);
                if ("toString".equals(name)) return "ProbeFunctionValueWatcher";
                return null;
            }
        };
        Object watcher = Proxy.newProxyInstance(
                watcherClass.getClassLoader(), new Class<?>[]{watcherClass}, handler);
        Method reg = findMethod(fn, "registerFunctionValueWatcher", watcherClass);
        if (reg == null) {
            String s = "值变化监听：未找到 registerFunctionValueWatcher";
            log.w("ADAPT", s);
            return s;
        }
        try {
            Object r = reg.invoke(fn, watcher);
            log.i("ADAPT", "registerFunctionValueWatcher 返回=" + r);
        } catch (Throwable t) {
            String s = "值变化监听：注册失败 " + t;
            log.w("ADAPT", s);
            return s;
        }
        log.i("ADAPT", "监听已注册，等待 " + waitMs + "ms；此时可在车上切换驾驶模式/启停观察回调");
        try {
            Thread.sleep(waitMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        // 尽量注销，避免探针持有回调；找不到注销方法则随进程退出释放
        Method unreg = findMethod(fn, "unregisterFunctionValueWatcher", watcherClass);
        if (unreg != null) {
            try {
                unreg.invoke(fn, watcher);
                log.i("ADAPT", "已注销值变化监听");
            } catch (Throwable ignored) {
            }
        }
        String s = "值变化监听：注册成功，int 回调=" + intCb.get() + " float 回调=" + floatCb.get()
                + (intCb.get() > 0 ? "（最后 func=" + last[0] + " zone=" + last[1] + " value=" + last[2] + "）" : "")
                + "\n判定：注册成功即可支撑驾驶模式记忆；若切模式后回调仍为 0 则需轮询兜底";
        log.i("ADAPT", s);
        return s;
    }

    /** 定向长窗口：边监听值变化回调、边 500ms 轮询驾驶模式与启停，判定回调与轮询两条路径。 */
    static String watchDriveMode(Context ctx, final ProbeLog log, long durationMs) {
        log.i("ADAPT/WATCH", "=== 驾驶模式定向监听 " + durationMs + "ms（500ms 轮询 + 被动订阅）===");
        Object fn = connectFunction(ctx, log);
        if (fn == null) return "驾驶模式定向监听：无 ICarFunction 句柄";
        final AtomicInteger intCb = new AtomicInteger();
        final StringBuilder cbDetail = new StringBuilder();
        Object watcher = null;
        try {
            Class<?> wc = Class.forName(CLS_VALUE_WATCHER);
            InvocationHandler h = new InvocationHandler() {
                @Override public Object invoke(Object proxy, Method method, Object[] args) {
                    if ("onFunctionValueChanged".equals(method.getName())) {
                        intCb.incrementAndGet();
                        int func = args != null && args.length > 0 && args[0] instanceof Integer ? (Integer) args[0] : -1;
                        int zone = args != null && args.length > 1 && args[1] instanceof Integer ? (Integer) args[1] : -1;
                        int value = args != null && args.length > 2 && args[2] instanceof Integer ? (Integer) args[2] : -1;
                        String line = "onFunctionValueChanged func=" + func + " zone=" + zone + " value=" + value;
                        cbDetail.append(line).append('\n');
                        log.i("ADAPT/CB", line);
                    }
                    if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                    if ("equals".equals(method.getName())) return proxy == (args == null ? null : args[0]);
                    if ("toString".equals(method.getName())) return "ProbeDriveModeWatcher";
                    return null;
                }
            };
            watcher = Proxy.newProxyInstance(wc.getClassLoader(), new Class<?>[]{wc}, h);
            Method reg = findMethod(fn, "registerFunctionValueWatcher", wc);
            if (reg != null) {
                reg.invoke(fn, watcher);
                log.i("ADAPT/WATCH", "值变化监听已注册");
            } else {
                log.w("ADAPT/WATCH", "未找到 registerFunctionValueWatcher");
                watcher = null;
            }
        } catch (Throwable t) {
            log.w("ADAPT/WATCH", "监听注册异常：" + rootCause(t));
            watcher = null;
        }

        long end = System.currentTimeMillis() + durationMs;
        int lastMode = -999999, lastIss = -999999;
        int polls = 0, modeChanges = 0, issChanges = 0;
        StringBuilder changes = new StringBuilder();
        StringBuilder seen = new StringBuilder();
        while (System.currentTimeMillis() < end) {
            Integer mode = readInt(fn, FUNC_DRIVE_MODE_SELECT, -1);
            Integer iss = readInt(fn, FUNC_ENGINE_STOP_START, -1);
            polls++;
            if (mode != null) {
                String tag = String.valueOf(mode);
                if (seen.indexOf(tag) < 0) seen.append(tag).append(' ');
                if (lastMode != -999999 && mode != lastMode) {
                    modeChanges++;
                    String line = "轮询发现驾驶模式变化：" + lastMode + " -> " + mode;
                    changes.append(line).append('\n');
                    log.i("ADAPT/WATCH", line);
                }
                lastMode = mode;
            }
            if (iss != null) {
                if (lastIss != -999999 && iss != lastIss) {
                    issChanges++;
                    String line = "轮询发现启停变化：" + lastIss + " -> " + iss;
                    changes.append(line).append('\n');
                    log.i("ADAPT/WATCH", line);
                }
                lastIss = iss;
            }
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (watcher != null) {
            try {
                Method unreg = findMethod(fn, "unregisterFunctionValueWatcher", watcher.getClass().getInterfaces()[0]);
                if (unreg != null) unreg.invoke(fn, watcher);
            } catch (Throwable ignored) {
            }
        }
        String s = "定向监听 " + (durationMs / 1000) + "s，轮询 " + polls + " 次\n"
                + "驾驶模式出现值=" + seen.toString().trim() + "（轮询变化 " + modeChanges + " 次）\n"
                + "启停轮询变化 " + issChanges + " 次\n"
                + "值变化回调 " + intCb.get() + " 次\n"
                + (changes.length() > 0 ? changes.toString() : "（轮询未见变化）")
                + (cbDetail.length() > 0 ? cbDetail.toString() : "")
                + "判定：若轮询有变化而回调为 0，正式 App 必须用轮询兜底；两者皆有则可用事件驱动";
        log.i("ADAPT/WATCH", s);
        return s;
    }

    /** 仅建立 Car -> ICarFunction 只读连接，供定向监听与 v2 WriteProbe 复用。 */
    static Object connectFunction(Context ctx, ProbeLog log) {
        try {
            Class.forName(CLS_ICAR_FUNCTION);
            Class<?> carClass = Class.forName(CLS_CAR);
            Object car = carClass.getMethod("create", Context.class).invoke(null, ctx);
            sCar = car;
            if (car == null) return null;
            log.i("ADAPT/WATCH", "Car.create() = " + car.getClass().getName());
            try {
                Class<?> wc = Class.forName(CLS_CONNECT_WATCHER);
                InvocationHandler h = new InvocationHandler() {
                    @Override public Object invoke(Object proxy, Method method, Object[] args) {
                        Class<?> rt = method.getReturnType();
                        if (rt == boolean.class) return true;
                        if (rt == int.class || rt == long.class || rt == short.class || rt == byte.class) return 0;
                        return null;
                    }
                };
                Object w = Proxy.newProxyInstance(wc.getClassLoader(), new Class<?>[]{wc}, h);
                Method reg = findMethod(car, "registerConnectWatcher", wc);
                if (reg != null) reg.invoke(car, w);
            } catch (Throwable ignored) {
            }
            Method connect = findMethod(car, "connect");
            if (connect != null) connect.invoke(car);
            for (int i = 0; i < 20; i++) {
                Object fn = resolveCarFunction(car);
                if (fn != null) {
                    sFn = fn;
                    log.i("ADAPT/WATCH", "ICarFunction 句柄就绪：" + fn.getClass().getName());
                    return fn;
                }
                Thread.sleep(300);
            }
        } catch (Throwable t) {
            log.w("ADAPT/WATCH", "连接异常：" + rootCause(t));
        }
        return null;
    }

    private static void probeFunc(ProbeLog log, StringBuilder summary, String name, int func,
                                  int[] zones, Object fn) {
        Boolean supported = isFunctionSupported(fn, func, 0);
        Boolean supportedNoZone = isFunctionSupported(fn, func, -1);
        Boolean effectiveSupported = supported != null ? supported : supportedNoZone;
        log.i("ADAPT", name + " func=" + func + " supported(zone0)=" + supported
                + " supported(noZone)=" + supportedNoZone);

        Integer raw = readInt(fn, func, -1);
        String path = "getFunctionValue(func)";
        if (raw == null) {
            for (int z : zones) {
                raw = readInt(fn, func, z);
                if (raw != null) {
                    path = "getFunctionValue(func,zone=" + z + ")";
                    break;
                }
            }
        }

        String line;
        if (raw == null) {
            line = name + "：读不到（supported=" + effectiveSupported + "）";
            log.w("ADAPT", line);
        } else {
            String note = "";
            if (func == FUNC_ENGINE_STOP_START) {
                if (raw == 0) note = " → 确凿关闭";
                else if (Boolean.TRUE.equals(effectiveSupported)) note = " → 确凿开启";
                else note = " → 读到 1 但支持状态未知（可能是信号缺失时的默认值 1）";
            } else if (func == FUNC_DRIVE_MODE_SELECT) {
                note = " → 模式 ID（经济=570491137 / 舒适=570491138 / 运动=570491139）";
            }
            line = name + "：raw=" + raw + " via " + path + " supported=" + effectiveSupported + note;
            log.i("ADAPT", line);
        }
        summary.append(line).append('\n');
    }

    static Object resolveCarFunction(Object car) {
        Method m = findMethod(car, "getICarFunction");
        if (m != null) {
            try {
                Object v = m.invoke(car);
                if (v != null) return v;
            } catch (Throwable ignored) {
            }
        }
        Object iCar = getICar(car);
        if (iCar != null) {
            Method inner = findMethod(iCar, "getICarFunction");
            if (inner != null) {
                try {
                    return inner.invoke(iCar);
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }

    /** Car -> ICar 句柄（用于 getSensorManager / getCarInfoManager 等）。 */
    static Object getICar(Object car) {
        if (car == null) return null;
        // E03 实测：Car.create() 返回 CarImpl，它本身就实现 ICar（直接提供
        // getSensorManager/getCarInfoManager/getHevManager/getICarFunction），
        // 不存在 getICar() 方法；此前按 getICar() 反射导致 ISensor/Fuel 通道恒为 null。
        if (findMethod(car, "getSensorManager") != null || findMethod(car, "getICarFunction") != null) {
            return car;
        }
        Method m = findMethod(car, "getICar");
        if (m == null) return null;
        try {
            return m.invoke(car);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 按常量名从运行时类、接口与已知宿主类反射解析 int 常量；找不到返回 fallback。 */
    static Integer resolveConst(String name, Integer fallback) {
        LinkedHashSet<Class<?>> classes = new LinkedHashSet<>();
        if (sFn != null) expand(sFn.getClass(), classes, 2);
        if (sCar != null) expand(sCar.getClass(), classes, 2);
        String[] known = new String[]{
                "com.ecarx.xui.adaptapi.car.vehicle.IBcm",
                "com.ecarx.xui.adaptapi.vehicle.VehicleWindow",
                "com.ecarx.xui.adaptapi.vehicle.VehicleDoor",
                "com.ecarx.xui.adaptapi.car.base.ICarFunction",
                "com.ecarx.xui.adaptapi.car.ISensor",
                "com.ecarx.xui.adaptapi.car.vehicle.ICarInfo",
                "com.ecarx.xui.adaptapi.car.info.ICarInfo",
        };
        for (String cn : known) {
            try {
                expand(Class.forName(cn), classes, 1);
            } catch (Throwable ignored) {
            }
        }
        for (Class<?> c : classes) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                Object v = f.get(null);
                if (v instanceof Integer) return (Integer) v;
            } catch (Throwable ignored) {
            }
        }
        return fallback;
    }

    private static void expand(Class<?> cls, LinkedHashSet<Class<?>> out, int depth) {
        if (cls == null || !out.add(cls) || depth <= 0) return;
        try {
            for (Class<?> n : cls.getDeclaredClasses()) expand(n, out, depth - 1);
        } catch (Throwable ignored) {
        }
        for (Class<?> i : cls.getInterfaces()) expand(i, out, depth - 1);
        expand(cls.getSuperclass(), out, depth - 1);
    }

    static Boolean isFunctionSupported(Object f, int func, int zone) {
        if (f == null) return null;
        if (zone >= 0) {
            Method m2 = findMethod(f, "isFunctionSupported", int.class, int.class);
            if (m2 != null) {
                try {
                    return statusToBool(m2.invoke(f, func, zone));
                } catch (Throwable ignored) {
                }
            }
        }
        Method m1 = findMethod(f, "isFunctionSupported", int.class);
        if (m1 != null) {
            try {
                return statusToBool(m1.invoke(f, func));
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    static Boolean statusToBool(Object status) {
        if (status == null) return null;
        if (status instanceof Boolean) return (Boolean) status;
        try {
            String name = status instanceof Enum<?> ? ((Enum<?>) status).name() : status.toString();
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.contains("active") && !lower.contains("not")) return true;
            if (lower.contains("notavailable") || lower.contains("unavailable") || lower.contains("inactive")) return false;
        } catch (Throwable ignored) {
        }
        return null;
    }

    static Integer readInt(Object f, int func, int zone) {
        if (f == null) return null;
        if (zone >= 0) {
            Integer v = invokeGet(f, func, zone);
            if (v != null) return v;
        } else {
            Integer v = invokeGet(f, func, -1);
            if (v != null) return v;
        }
        return null;
    }

    static Integer invokeGet(Object f, int func, int zoneOrNeg) {
        Method m = zoneOrNeg >= 0
                ? findMethod(f, "getFunctionValue", int.class, int.class)
                : findMethod(f, "getFunctionValue", int.class);
        if (m == null) return null;
        try {
            Object v = zoneOrNeg >= 0 ? m.invoke(f, func, zoneOrNeg) : m.invoke(f, func);
            return toInt(v);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Integer toInt(Object v) {
        if (v instanceof Integer) return (Integer) v;
        if (v instanceof Float) return ((Float) v).intValue();
        if (v instanceof Double) return ((Double) v).intValue();
        if (v instanceof Long) return ((Long) v).intValue();
        if (v instanceof Boolean) return ((Boolean) v) ? 1 : 0;
        return null;
    }

    /** 浮点通道：getCustomizeFunctionValue(int, int)（车窗逐扇开度 / 空调温度）。 */
    static Float readFloat(Object f, int func, int zone) {
        if (f == null) return null;
        Method m = findMethod(f, "getCustomizeFunctionValue", int.class, int.class);
        if (m == null) return null;
        try {
            Object v = m.invoke(f, func, zone);
            if (v instanceof Float) return (Float) v;
            if (v instanceof Double) return ((Double) v).floatValue();
            if (v instanceof Integer) return ((Integer) v).floatValue();
            return null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 在类自身、父类与全部接口中按签名查找方法（兼容固件实现类重载）。 */
    static Method findMethod(Object target, String name, Class<?>... params) {
        if (target == null) return null;
        return findMethodInClass(target.getClass(), name, params);
    }

    static Method findMethodInClass(Class<?> cls, String name, Class<?>... params) {
        if (cls == null) return null;
        try {
            Method m = cls.getDeclaredMethod(name, params);
            m.setAccessible(true);
            return m;
        } catch (Throwable ignored) {
        }
        for (Class<?> iface : cls.getInterfaces()) {
            Method m = findMethodInClass(iface, name, params);
            if (m != null) return m;
        }
        return findMethodInClass(cls.getSuperclass(), name, params);
    }

    /** 按方法名与参数个数查找（用于跨固件版本不固定参数签名的方法）。 */
    static Method findMethod(Object target, String name, int paramCount) {
        if (target == null) return null;
        return findMethodByCount(target.getClass(), name, paramCount);
    }

    private static Method findMethodByCount(Class<?> cls, String name, int paramCount) {
        if (cls == null) return null;
        for (Method m : cls.getDeclaredMethods()) {
            if (m.getName().equals(name) && m.getParameterTypes().length == paramCount) {
                m.setAccessible(true);
                return m;
            }
        }
        for (Class<?> iface : cls.getInterfaces()) {
            Method m = findMethodByCount(iface, name, paramCount);
            if (m != null) return m;
        }
        return findMethodByCount(cls.getSuperclass(), name, paramCount);
    }
}
