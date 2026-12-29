package com.lynkco.e03probe;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * v3：ECARX DIM（仪表）数据通道只读探针。
 *
 * 背景：E03 系统自带的 ecarx.adaptapi.jar 内有 com.ecarx.xui.adaptapi.diminteraction 包，
 * 提供导航/媒体/电话/联系人/空调/语音等「车机→仪表」推送接口；高德导航数据即走此类通道。
 * 本类只做三件事（绝不调用任何 update / notify / set 方法，绝不向仪表写数据）：
 *   1. inspect：检查 DimInteraction 类可见性、create/connect 绑定、各 Interaction 是否可取、
 *      getShowPresentationOption / getSupportedRankingType 当前值、公开常量值；
 *   2. observe：注册各通道回调（Dim/Navi/Media/Phone/Contacts/Vr）与广播监听
 *      （xui.intent.action.TPMS_WARNING、AUTONAVI_STANDARD_BROADCAST_SEND），
 *      在用户按多功能方向盘切换仪表卡片/切歌时记录回调与 showPresentationOption 变化；
 *   3. 不做任何写操作，不干扰原车高德/媒体。
 *
 * 说明：使用反射访问系统类，不打包 ecarx.adaptapi.jar；不使用 Java 8 lambda。
 */
final class DimProbe {
    static final String CLS_DIM = "com.ecarx.xui.adaptapi.diminteraction.DimInteraction";
    static final String CLS_CONNECT_WATCHER = AdaptApiProbe.CLS_CONNECT_WATCHER;
    static final String ACTION_TPMS_WARNING = "xui.intent.action.TPMS_WARNING";
    static final String ACTION_AMAP_NAV = "AUTONAVI_STANDARD_BROADCAST_SEND";
    static final int UNKNOWN_INT = -999999;

    private DimProbe() {}

    private static final class Session {
        Object dim;
        Object navi;
        Object media;
        Object phone;
        Object contacts;
        Object climate;
        Object vr;
        final AtomicBoolean connected = new AtomicBoolean(false);
    }

    // ------------------------------------------------------------------ 1. 只读接口面检查

    static String inspect(Context ctx, ProbeLog log) {
        log.i("DIM", "=== DIM 仪表数据通道只读探测（不调用任何 update*/notify*/set*）===");
        StringBuilder sb = new StringBuilder("DIM 仪表数据通道只读探测\n");
        Class<?> cls;
        try {
            cls = Class.forName(CLS_DIM);
            sb.append("DimInteraction 类可见=是（").append(cls.getName()).append("）\n");
            log.i("DIM", "DimInteraction 类可见：是");
        } catch (Throwable t) {
            String msg = "DimInteraction 类不可见：" + AdaptApiProbe.rootCause(t);
            sb.append(msg).append('\n');
            log.w("DIM", msg);
            return sb.toString();
        }

        sb.append("方法面：").append(methodInventory(cls)).append('\n');
        sb.append("常量：").append(constants(cls)).append('\n');

        Session s = open(ctx, log);
        if (s == null) {
            sb.append("绑定=失败（见上日志；可能 DiServer 不存在/未导出/被权限拦截）\n");
            log.w("DIM", "DIM 绑定失败，无法继续检查通道");
            return sb.toString();
        }
        sb.append("绑定=connect() 已调用，connected=").append(s.connected.get()).append('\n');
        sb.append("getNaviInteraction=").append(desc(s.navi)).append('\n');
        sb.append("getMediaInteraction=").append(desc(s.media)).append('\n');
        sb.append("getPhoneCallInteraction=").append(desc(s.phone)).append('\n');
        sb.append("getContactsInteraction=").append(desc(s.contacts)).append('\n');
        sb.append("getClimateInteraction=").append(desc(s.climate)).append('\n');
        sb.append("getVrInteraction=").append(desc(s.vr)).append('\n');
        sb.append("getShowPresentationOption=").append(invokeInt(s.dim, "getShowPresentationOption", log)).append('\n');
        sb.append("getSupportedRankingType=").append(invokeInt(s.dim, "getSupportedRankingType", log)).append('\n');
        sb.append("判定：");
        int nonNull = countNonNull(s);
        if (nonNull > 0) {
            sb.append("至少 ").append(nonNull).append(" 个通道可获取 → 普通 APK 有机会向仪表推送数据；")
                    .append("下一步用「监听 DIM 回调与方向盘切换」验证回调/切换事件是否分发给本应用");
        } else {
            sb.append("连接成功但所有 Interaction 均为 null → 服务端可能按 UID/包名/appType 做了来源过滤");
        }
        close(s, log);
        log.i("DIM", sb.toString());
        return sb.toString();
    }

    private static int countNonNull(Session s) {
        int n = 0;
        if (s.navi != null) n++;
        if (s.media != null) n++;
        if (s.phone != null) n++;
        if (s.contacts != null) n++;
        if (s.climate != null) n++;
        if (s.vr != null) n++;
        return n;
    }

    private static String desc(Object o) {
        return o == null ? "null" : ("非null（" + o.getClass().getName() + "）");
    }

    private static String methodInventory(Class<?> cls) {
        String[] wanted = new String[]{
                "connect", "disconnect", "registerConnectWatcher", "unregisterConnectWatcher",
                "getNaviInteraction", "getMediaInteraction", "getPhoneCallInteraction",
                "getContactsInteraction", "getClimateInteraction", "getVrInteraction",
                "registerInteractionCallback", "unregisterInteractionCallback",
                "getShowPresentationOption", "getSupportedRankingType",
                "setPresentationToDimSwitch", "updateAvgFuleRanking"
        };
        List<String> sigs = new ArrayList<String>();
        Method[] ms = cls.getMethods();
        for (int i = 0; i < ms.length; i++) {
            String n = ms[i].getName();
            boolean hit = false;
            for (int j = 0; j < wanted.length; j++) {
                if (wanted[j].equals(n)) { hit = true; break; }
            }
            if (!hit) continue;
            String sig = n + "(" + params(ms[i].getParameterTypes()) + ")";
            if (!sigs.contains(sig)) sigs.add(sig);
        }
        return sigs.toString();
    }

    private static String params(Class<?>[] types) {
        if (types == null || types.length == 0) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < types.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(types[i].getSimpleName());
        }
        return sb.toString();
    }

    private static String constants(Class<?> cls) {
        String[] names = new String[]{
                "APP_TYPE_AMAP", "APP_TYPE_DEFAULT", "APP_TYPE_NAVI", "APP_TYPE_MEDIA", "APP_TYPE_PHONECALL",
                "SHOW_PRESENTATION_ALWAYS", "SHOW_PRESENTATION_NAVI_ROUTE", "SHOW_PRESENTATION_NEVER"
        };
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < names.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append(names[i]).append('=');
            try {
                Field f = cls.getField(names[i]);
                sb.append(String.valueOf(f.get(null)));
            } catch (Throwable t) {
                sb.append("?");
            }
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ 2. 只读监听回调与方向盘切换

    static String observe(Context ctx, ProbeLog log, int seconds) {
        log.i("DIM/CB", "=== DIM 回调与方向盘切换只读监听 " + seconds + "s（不写仪表）===");
        final Session s = open(ctx, log);
        if (s == null) return "DIM 监听：无法连接 DimInteraction（先执行「检测 DIM 仪表接口」看失败原因）";

        final List<String> events = Collections.synchronizedList(new ArrayList<String>());
        final AtomicInteger cbCount = new AtomicInteger();
        final AtomicInteger showOption = new AtomicInteger(UNKNOWN_INT);
        final AtomicInteger bcCount = new AtomicInteger();

        // 注册各通道回调（仅监听，不写任何数据）
        Object dimCb = registerCallback(s.dim, "registerInteractionCallback",
                "com.ecarx.xui.adaptapi.diminteraction.DimInteraction$IInteractionCallback",
                "DIM", log, events, cbCount, showOption);
        Object naviCb = registerCallback(s.navi, "registerNavigationInteractionCallback",
                "com.ecarx.xui.adaptapi.diminteraction.INaviInteraction$INavigationInteractionCallback",
                "NAVI", log, events, cbCount, showOption);
        Object mediaCb = registerCallback(s.media, "setMediaInteractionCallback",
                "com.ecarx.xui.adaptapi.diminteraction.IMediaInteraction$IMediaInteractionCallback",
                "MEDIA", log, events, cbCount, showOption);
        Object phoneCb = registerCallback(s.phone, "registerPhoneCallback",
                "com.ecarx.xui.adaptapi.diminteraction.IPhoneCallInteraction$IPhoneCallInteractionCallback",
                "PHONE", log, events, cbCount, showOption);
        Object contactsCb = registerCallback(s.contacts, "registerContactsInteractionCallback",
                "com.ecarx.xui.adaptapi.diminteraction.IContactsInteraction$IContactsInteractionCallback",
                "CONTACTS", log, events, cbCount, showOption);
        Object vrCb = registerCallback(s.vr, "registerVrCallback",
                "com.ecarx.xui.adaptapi.diminteraction.IVrInteraction$IVrInteractionCallback",
                "VR", log, events, cbCount, showOption);

        // 广播监听：胎压警告线索 + 高德导航状态广播（只注册接收，不发送任何广播）
        BroadcastReceiver br = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                String act = intent == null ? "(null)" : String.valueOf(intent.getAction());
                StringBuilder ex = new StringBuilder();
                Bundle b = intent == null ? null : intent.getExtras();
                if (b != null) {
                    for (String k : b.keySet()) {
                        Object v = b.get(k);
                        ex.append(k).append('=').append(String.valueOf(v)).append(' ');
                    }
                }
                String line = "BROADCAST " + act + " " + ex.toString().trim();
                if (line.length() > 400) line = line.substring(0, 400) + "...";
                bcCount.incrementAndGet();
                if (events.size() < 300) events.add(line);
                log.i("DIM/BC", line);
            }
        };
        boolean tpmsReg = registerBroadcast(ctx, br, ACTION_TPMS_WARNING, log);
        boolean amapReg = registerBroadcast(ctx, br, ACTION_AMAP_NAV, log);

        int initOption = invokeInt(s.dim, "getShowPresentationOption", log);
        int lastOption = initOption;
        int optionChanges = 0;
        long end = System.currentTimeMillis() + seconds * 1000L;
        while (System.currentTimeMillis() < end) {
            sleep(1000);
            int cur = invokeInt(s.dim, "getShowPresentationOption", log);
            if (cur != lastOption && cur != UNKNOWN_INT) {
                optionChanges++;
                String line = "getShowPresentationOption 变化：" + lastOption + " -> " + cur;
                if (events.size() < 300) events.add(line);
                log.i("DIM/CB", line);
                lastOption = cur;
            }
        }

        // 清理：反注册回调/广播并断开连接
        unregisterCallback(s.dim, "unregisterInteractionCallback", dimCb, log);
        unregisterCallback(s.navi, "unregisterNavigationInteractionCallback", naviCb, log);
        unregisterCallback(s.media, "unsetMediaInteractionCallback", mediaCb, log);
        unregisterCallback(s.phone, "unRegisterPhoneCallback", phoneCb, log);
        unregisterCallback(s.contacts, "unregisterContactsInteractionCallback", contactsCb, log);
        unregisterCallback(s.vr, "unRegisterVrCallback", vrCb, log);
        try {
            ctx.getApplicationContext().unregisterReceiver(br);
        } catch (Throwable ignored) {
        }
        close(s, log);

        StringBuilder sb = new StringBuilder("DIM 回调与方向盘切换只读监听 " + seconds + "s\n");
        sb.append("连接状态=").append(s.connected.get()).append('\n');
        sb.append("已注册回调：DIM=").append(dimCb != null)
                .append(" NAVI=").append(naviCb != null)
                .append(" MEDIA=").append(mediaCb != null)
                .append(" PHONE=").append(phoneCb != null)
                .append(" CONTACTS=").append(contactsCb != null)
                .append(" VR=").append(vrCb != null).append('\n');
        sb.append("广播监听：TPMS_WARNING=").append(tpmsReg ? "已注册" : "注册失败/被拦")
                .append(" AUTONAVI_STANDARD=").append(amapReg ? "已注册" : "注册失败/被拦").append('\n');
        sb.append("回调总数=").append(cbCount.get()).append(" 广播总数=").append(bcCount.get()).append('\n');
        sb.append("getShowPresentationOption：初始=").append(initOption)
                .append(" 结束=").append(lastOption).append(" 变化次数=").append(optionChanges).append('\n');
        synchronized (events) {
            if (events.isEmpty()) {
                sb.append("事件：无（期间若按方向盘切换仪表卡片/切歌仍无回调，说明回调未分发给普通 APK，或本应用不是激活来源）\n");
            } else {
                sb.append("事件列表（最多 80 条）：\n");
                for (int i = 0; i < events.size() && i < 80; i++) {
                    sb.append("  ").append(events.get(i)).append('\n');
                }
            }
        }
        sb.append("判定：");
        if (cbCount.get() > 0) {
            sb.append("普通 APK 可收到 DIM 回调（含方向盘/仪表侧动作或切换事件）→ 双向互动通道存在");
        } else if (bcCount.get() > 0) {
            sb.append("DIM 回调未收到，但收到了系统/高德广播（见事件列表），仅单向旁路可观测");
        } else {
            sb.append("未观测到回调或广播；需结合「检测 DIM 仪表接口」的绑定/通道结果判断");
        }
        log.i("DIM/CB", sb.toString());
        return sb.toString();
    }

    private static boolean registerBroadcast(Context ctx, BroadcastReceiver br, String action, ProbeLog log) {
        try {
            IntentFilter f = new IntentFilter(action);
            ctx.getApplicationContext().registerReceiver(br, f);
            log.i("DIM/CB", "广播监听已注册：" + action);
            return true;
        } catch (Throwable t) {
            log.w("DIM/CB", "广播监听注册失败 " + action + "：" + AdaptApiProbe.rootCause(t));
            return false;
        }
    }

    // ------------------------------------------------------------------ 3. 反射/代理工具

    private static Session open(Context ctx, ProbeLog log) {
        final Session s = new Session();
        try {
            Class<?> cls = Class.forName(CLS_DIM);
            Method create = cls.getMethod("create", Context.class);
            Object dim = create.invoke(null, ctx);
            if (dim == null) {
                log.w("DIM", "DimInteraction.create() 返回 null");
                return null;
            }
            s.dim = dim;
            log.i("DIM", "DimInteraction.create() = " + dim.getClass().getName());
        } catch (Throwable t) {
            log.w("DIM", "DimInteraction 创建失败：" + AdaptApiProbe.rootCause(t));
            return null;
        }
        try {
            Class<?> wc = Class.forName(CLS_CONNECT_WATCHER);
            InvocationHandler h = new InvocationHandler() {
                @Override public Object invoke(Object proxy, Method method, Object[] args) {
                    String name = method.getName();
                    String low = name.toLowerCase(java.util.Locale.ROOT);
                    if (low.contains("disconnect")) s.connected.set(false);
                    else if (low.contains("connect")) s.connected.set(true);
                    log.i("DIM", "连接回调 " + name);
                    Class<?> rt = method.getReturnType();
                    if (rt == boolean.class) return Boolean.TRUE;
                    if (rt == int.class || rt == long.class || rt == short.class || rt == byte.class) return Integer.valueOf(0);
                    return null;
                }
            };
            ClassLoader wcl = wc.getClassLoader();
            if (wcl == null) wcl = DimProbe.class.getClassLoader();
            Object watcher = Proxy.newProxyInstance(wcl, new Class<?>[]{wc}, h);
            Method reg = AdaptApiProbe.findMethod(s.dim, "registerConnectWatcher", wc);
            if (reg != null) {
                reg.invoke(s.dim, watcher);
                log.i("DIM", "registerConnectWatcher 成功");
            } else {
                log.w("DIM", "未找到 registerConnectWatcher，继续 connect()");
            }
        } catch (Throwable t) {
            log.w("DIM", "注册连接监听失败（不影响后续尝试）：" + AdaptApiProbe.rootCause(t));
        }
        try {
            Method connect = AdaptApiProbe.findMethod(s.dim, "connect");
            if (connect != null) {
                connect.invoke(s.dim);
                log.i("DIM", "connect() 调用完成");
            } else {
                log.w("DIM", "未找到 connect()");
            }
        } catch (Throwable t) {
            log.w("DIM", "connect() 异常：" + AdaptApiProbe.rootCause(t));
        }
        for (int i = 0; i < 20; i++) {
            if (s.connected.get()) break;
            sleep(300);
        }
        log.i("DIM", "连接状态 connected=" + s.connected.get());
        s.navi = getter(s.dim, "getNaviInteraction", log);
        s.media = getter(s.dim, "getMediaInteraction", log);
        s.phone = getter(s.dim, "getPhoneCallInteraction", log);
        s.contacts = getter(s.dim, "getContactsInteraction", log);
        s.climate = getter(s.dim, "getClimateInteraction", log);
        s.vr = getter(s.dim, "getVrInteraction", log);
        return s;
    }

    private static void close(Session s, ProbeLog log) {
        if (s == null || s.dim == null) return;
        try {
            Method m = AdaptApiProbe.findMethod(s.dim, "disconnect");
            if (m != null) {
                m.invoke(s.dim);
                log.i("DIM", "disconnect() 完成");
            }
        } catch (Throwable t) {
            log.w("DIM", "disconnect() 异常：" + AdaptApiProbe.rootCause(t));
        }
    }

    private static Object getter(Object target, String name, ProbeLog log) {
        if (target == null) return null;
        try {
            Method m = AdaptApiProbe.findMethod(target, name);
            if (m == null) return null;
            return m.invoke(target);
        } catch (Throwable t) {
            log.w("DIM", name + " 异常：" + AdaptApiProbe.rootCause(t));
            return null;
        }
    }

    private static int invokeInt(Object target, String name, ProbeLog log) {
        if (target == null) return UNKNOWN_INT;
        try {
            Method m = AdaptApiProbe.findMethod(target, name);
            if (m == null) return UNKNOWN_INT;
            Object r = m.invoke(target);
            return r instanceof Number ? ((Number) r).intValue() : UNKNOWN_INT;
        } catch (Throwable t) {
            log.w("DIM", name + " 异常：" + AdaptApiProbe.rootCause(t));
            return UNKNOWN_INT;
        }
    }

    private static Object registerCallback(Object target, String registerMethod, String ifaceName,
                                           final String tag, final ProbeLog log, final List<String> events,
                                           final AtomicInteger count, final AtomicInteger showOption) {
        if (target == null) {
            log.w("DIM/CB", "跳过注册 " + ifaceName + "（目标 Interaction 为 null）");
            return null;
        }
        try {
            Class<?> iface = loadClass(ifaceName, target.getClass().getClassLoader());
            if (iface == null) {
                log.w("DIM/CB", "回调接口类不可见：" + ifaceName);
                return null;
            }
            InvocationHandler h = new InvocationHandler() {
                @Override public Object invoke(Object proxy, Method method, Object[] args) {
                    String name = method.getName();
                    if ("hashCode".equals(name)) return Integer.valueOf(System.identityHashCode(proxy));
                    if ("equals".equals(name)) return Boolean.valueOf(proxy == (args == null ? null : args[0]));
                    if ("toString".equals(name)) return tag + "CallbackProxy";
                    String line = tag + "." + name + "(" + argsToString(args) + ")";
                    count.incrementAndGet();
                    if (events.size() < 300) events.add(line);
                    log.i("DIM/CB", line);
                    if ("onShowPresentationOptionChanged".equals(name) && args != null && args.length > 0
                            && args[0] instanceof Integer) {
                        showOption.set(((Integer) args[0]).intValue());
                    }
                    Class<?> rt = method.getReturnType();
                    if (rt == boolean.class) return Boolean.FALSE;
                    if (rt == int.class || rt == long.class || rt == short.class || rt == byte.class) return Integer.valueOf(0);
                    if (rt == float.class || rt == double.class) return Double.valueOf(0);
                    return null;
                }
            };
            ClassLoader icl = iface.getClassLoader();
            if (icl == null) icl = DimProbe.class.getClassLoader();
            Object proxy = Proxy.newProxyInstance(icl, new Class<?>[]{iface}, h);
            Method reg = AdaptApiProbe.findMethod(target, registerMethod, iface);
            if (reg == null) {
                log.w("DIM/CB", "未找到注册方法 " + registerMethod + "(" + iface.getSimpleName() + ")");
                return null;
            }
            reg.invoke(target, proxy);
            log.i("DIM/CB", "已注册 " + registerMethod + " -> " + iface.getSimpleName());
            return proxy;
        } catch (Throwable t) {
            log.w("DIM/CB", "注册 " + ifaceName + " 失败：" + AdaptApiProbe.rootCause(t));
            return null;
        }
    }

    private static void unregisterCallback(Object target, String unregisterMethod, Object proxy, ProbeLog log) {
        if (target == null || proxy == null) return;
        try {
            Class<?> iface = proxy.getClass().getInterfaces().length > 0 ? proxy.getClass().getInterfaces()[0] : null;
            if (iface == null) return;
            Method unreg = AdaptApiProbe.findMethod(target, unregisterMethod, iface);
            if (unreg != null) unreg.invoke(target, proxy);
        } catch (Throwable t) {
            log.w("DIM/CB", "反注册 " + unregisterMethod + " 失败：" + AdaptApiProbe.rootCause(t));
        }
    }

    private static Class<?> loadClass(String name, ClassLoader cl) {
        try {
            return Class.forName(name, false, cl);
        } catch (Throwable ignored) {
        }
        try {
            return Class.forName(name);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String argsToString(Object[] args) {
        if (args == null || args.length == 0) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < args.length; i++) {
            if (i > 0) sb.append(", ");
            Object o = args[i];
            if (o == null) {
                sb.append("null");
            } else if (o instanceof Object[]) {
                Object[] arr = (Object[]) o;
                sb.append('[');
                for (int j = 0; j < arr.length && j < 8; j++) {
                    if (j > 0) sb.append(',');
                    sb.append(String.valueOf(arr[j]));
                }
                sb.append(']');
            } else {
                String s = String.valueOf(o);
                if (s.length() > 120) s = s.substring(0, 120) + "...";
                sb.append(s);
            }
        }
        return sb.toString();
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
