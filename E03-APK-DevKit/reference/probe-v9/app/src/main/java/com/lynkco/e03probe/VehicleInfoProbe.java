package com.lynkco.e03probe;

import android.content.Context;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * v3：车辆基础信息只读探测。
 *
 * 目标：读取 车速、转速、挡位、水温、续航、总里程、油量、油门深度、油耗 等基础信息。
 * 数据通道（全部只读，不调用任何 set* / 写方法）：
 *   1. ECARX ISensor：连续传感器（车速/转速/水温/续航/总里程/油量/环温/EV电量/方向盘转角）
 *      + 事件传感器（挡位/点火状态/手刹状态，通过 getSensorEvent 读取）
 *      + IVirtualSensor 常量（瞬时油耗/平均油耗/单次点火平均油耗/潜在续航/充放电续航/EV电量%）
 *   2. ECARX ITripData（ICar.getHevManager().getTripData()）：行程油耗/电耗/里程/时长、平均油耗/电耗
 *   3. ECARX ICarInfo：油箱容量、限速、车型等静态信息
 *   4. Android 标准 CarPropertyManager（android.car.*，若车机暴露）：标准车辆属性兜底
 *
 * 说明：ECARX adaptapi.jar 的公开接口里没有「油门深度」对应的传感器或方法；
 * 本探针会在标准 CarPropertyManager 里尝试常见属性名（如 ACCELERATOR_PEDAL_POSITION），
 * 若仍拿不到会在结果中明确标注「未发现公开接口」。
 * 数值均为车端原始值，单位/缩放需与仪表对照确认。
 */
final class VehicleInfoProbe {
    private static final String CLS_SENSOR = "com.ecarx.xui.adaptapi.car.sensor.ISensor";
    private static final String CLS_VIRTUAL_SENSOR = "com.ecarx.xui.adaptapi.car.sensor.IVirtualSensor";
    private static final String CLS_SENSOR_EVENT = "com.ecarx.xui.adaptapi.car.sensor.ISensorEvent";
    private static final String CLS_CAR_INFO = "com.ecarx.xui.adaptapi.car.base.ICarInfo";
    private static final String CLS_TRIP_DATA = "com.ecarx.xui.adaptapi.car.hev.ITripData";

    private VehicleInfoProbe() {}

    private static final class Sig {
        final String label;
        final int id;
        final boolean event;
        final String source;
        final String constName;
        boolean readable;
        float last;
        float min = Float.NaN;
        float max = Float.NaN;
        int lastEvent = Integer.MIN_VALUE;
        int changes;
        String lastText;

        Sig(String label, int id, boolean event, String source, String constName) {
            this.label = label;
            this.id = id;
            this.event = event;
            this.source = source;
            this.constName = constName;
        }
    }

    /**
     * @param seconds 0=快照；>0=每 500ms 采样并记录变化（适合启动发动机/挂挡/踩油门观察动态值）
     */
    static String read(Context ctx, ProbeLog log, int seconds) {
        log.i("VEH/INFO", "=== 车辆基础信息只读探测" + (seconds > 0 ? "（动态采样 " + seconds + "s）" : "（快照）") + " ===");
        StringBuilder sb = new StringBuilder("车辆基础信息只读探测")
                .append(seconds > 0 ? "（动态采样 " + seconds + "s）" : "（快照）").append('\n');

        Object car = ensureCar(ctx, log);
        if (car == null) {
            String msg = "Car 句柄不可用（ECARX AdaptAPI 未连接）";
            sb.append(msg).append('\n');
            log.w("VEH/INFO", msg);
            return sb.toString();
        }
        Object iCar = AdaptApiProbe.getICar(car);
        if (iCar == null) {
            String msg = "getICar() 返回 null（服务未连接或权限受限）";
            sb.append(msg).append('\n');
            log.w("VEH/INFO", msg);
            return sb.toString();
        }

        // ---------- 1. ISensor 连续/事件传感器 ----------
        Object sensor = invoke(iCar, "getSensorManager", log, "getSensorManager");
        List<Sig> sigs = new ArrayList<Sig>();
        if (sensor == null) {
            sb.append("ISensor 句柄不可用（getSensorManager 返回 null）\n");
            log.w("VEH/INFO", "ISensor 句柄不可用");
        } else {
            sb.append("ISensor 句柄=").append(sensor.getClass().getName()).append('\n');
            addSignal(sigs, sb, log, "车速", CLS_SENSOR, "SENSOR_TYPE_CAR_SPEED", null, false);
            addSignal(sigs, sb, log, "发动机转速", CLS_SENSOR, "SENSOR_TYPE_RPM", null, false);
            addSignal(sigs, sb, log, "冷却液温度(水温)", CLS_SENSOR, "SENSOR_TYPE_ENGINE_COOLANT_TEMPERATURE", null, false);
            addSignal(sigs, sb, log, "续航里程", CLS_SENSOR, "SENSOR_TYPE_ENDURANCE_MILEAGE", 1050624, false);
            addSignal(sigs, sb, log, "总里程", CLS_SENSOR, "SENSOR_TYPE_ODOMETER", 1050368, false);
            addSignal(sigs, sb, log, "油量(原始)", CLS_SENSOR, "SENSOR_TYPE_FUEL_LEVEL", 1050112, false);
            addSignal(sigs, sb, log, "环境温度", CLS_SENSOR, "SENSOR_TYPE_TEMPERATURE_AMBIENT", 1051392, false);
            addSignal(sigs, sb, log, "动力电池电量", CLS_SENSOR, "SENSOR_TYPE_EV_BATTERY_LEVEL", null, false);
            addSignal(sigs, sb, log, "方向盘转角", CLS_SENSOR, "SENSOR_TYPE_STEERING_WHEEL_ANGLE", null, false);
            addSignal(sigs, sb, log, "瞬时油耗", CLS_VIRTUAL_SENSOR, "TYPE_INS_FUEL_CONSUMPTION", null, false);
            addSignal(sigs, sb, log, "平均油耗", CLS_VIRTUAL_SENSOR, "TYPE_AVG_FUEL_CONSUMPTION", null, false);
            addSignal(sigs, sb, log, "单次点火平均油耗", CLS_VIRTUAL_SENSOR, "TYPE_AVG_FUEL_CONSUMPTION_ONE_IGNITION", null, false);
            addSignal(sigs, sb, log, "潜在续航", CLS_VIRTUAL_SENSOR, "TYPE_POTENTIAL_ENDURANCE_MILEAGE", 4211456, false);
            addSignal(sigs, sb, log, "充电续航", CLS_VIRTUAL_SENSOR, "TYPE_CHARGING_ENDURANCE_MILEAGE", null, false);
            addSignal(sigs, sb, log, "放电续航", CLS_VIRTUAL_SENSOR, "TYPE_DISCHARGING_ENDURANCE_MILEAGE", null, false);
            addSignal(sigs, sb, log, "动力电池电量%(虚拟)", CLS_VIRTUAL_SENSOR, "TYPE_EV_BATTERY_PERCENTAGE", null, false);
            addSignal(sigs, sb, log, "保养里程", CLS_VIRTUAL_SENSOR, "TYPE_MAINTENANCE_MILEAGE", null, false);
            addSignal(sigs, sb, log, "挡位", CLS_SENSOR, "SENSOR_TYPE_GEAR", null, true);
            addSignal(sigs, sb, log, "点火状态", CLS_SENSOR, "SENSOR_TYPE_IGNITION_STATE", null, true);
            addSignal(sigs, sb, log, "手刹状态", CLS_SENSOR, "SENSOR_TYPE_HANDBRAKE_STATE", null, true);
        }

        // ---------- 2. 读取 ISensor 当前值 ----------
        if (sensor != null) {
            sb.append("--- ISensor 当前值 ---\n");
            for (int i = 0; i < sigs.size(); i++) {
                Sig s = sigs.get(i);
                if (!s.readable) continue;
                if (s.event) {
                    Integer ev = readSensorEvent(sensor, s.id);
                    String text = eventLabel(s.constName, ev);
                    s.lastEvent = ev == null ? Integer.MIN_VALUE : ev.intValue();
                    s.lastText = text;
                    s.readable = ev != null;
                    String line = "  " + pad(s.label, 20) + " [" + s.source + " " + s.constName + "=" + s.id
                            + "] event=" + ev + " → " + text;
                    sb.append(line).append('\n');
                    log.i("VEH/INFO", line);
                } else {
                    Float v = readSensorFloat(sensor, s.id);
                    String sup = String.valueOf(readSensorSupported(sensor, s.id));
                    s.last = v == null ? Float.NaN : v.floatValue();
                    s.min = s.last;
                    s.max = s.last;
                    s.readable = v != null;
                    String line = "  " + pad(s.label, 20) + " [" + s.source + " " + s.constName + "=" + s.id
                            + "] raw=" + v + " supported=" + sup;
                    sb.append(line).append('\n');
                    log.i("VEH/INFO", line);
                }
            }
            sb.append("  注：以上为车端原始值，单位/缩放（km/h、rpm、℃、km、L 或 %）需与仪表对照确认\n");
        }

        // ---------- 3. 动态采样 ----------
        if (sensor != null && seconds > 0) {
            sb.append("--- 动态采样 ").append(seconds).append("s（每 500ms）---\n");
            long end = System.currentTimeMillis() + seconds * 1000L;
            int samples = 0;
            while (System.currentTimeMillis() < end) {
                samples++;
                for (int i = 0; i < sigs.size(); i++) {
                    Sig s = sigs.get(i);
                    if (!s.readable) continue;
                    if (s.event) {
                        Integer ev = readSensorEvent(sensor, s.id);
                        if (ev == null) continue;
                        if (ev.intValue() != s.lastEvent) {
                            s.changes++;
                            s.lastEvent = ev.intValue();
                            s.lastText = eventLabel(s.constName, ev);
                            String line = "  变化 " + s.label + " → " + s.lastText + "（raw=" + ev + "）";
                            sb.append(line).append('\n');
                            log.i("VEH/INFO", line);
                        }
                    } else {
                        Float v = readSensorFloat(sensor, s.id);
                        if (v == null) continue;
                        float f = v.floatValue();
                        if (Float.isNaN(s.last)) {
                            s.last = f;
                            s.min = f;
                            s.max = f;
                            continue;
                        }
                        if (f != s.last) {
                            s.changes++;
                            s.last = f;
                            if (f < s.min) s.min = f;
                            if (f > s.max) s.max = f;
                            String line = "  变化 " + s.label + " → " + f;
                            sb.append(line).append('\n');
                            log.i("VEH/INFO", line);
                        }
                    }
                }
                sleep(500);
            }
            sb.append("  采样 ").append(samples).append(" 轮；变化汇总：\n");
            for (int i = 0; i < sigs.size(); i++) {
                Sig s = sigs.get(i);
                if (!s.readable) continue;
                if (s.event) {
                    sb.append("    ").append(pad(s.label, 20)).append(" latest=").append(s.lastText)
                            .append(" changes=").append(s.changes).append('\n');
                } else {
                    sb.append("    ").append(pad(s.label, 20)).append(" latest=").append(s.last)
                            .append(" min=").append(s.min).append(" max=").append(s.max)
                            .append(" changes=").append(s.changes).append('\n');
                }
            }
        }

        // ---------- 4. ITripData 行程/油耗 ----------
        sb.append("--- ITripData 行程与油耗（ICar.getHevManager().getTripData()）---\n");
        Object hev = invoke(iCar, "getHevManager", log, "getHevManager");
        Object trip = hev == null ? null : invoke(hev, "getTripData", log, "getTripData");
        if (trip == null) {
            sb.append("  ITripData 不可用（getHevManager/getTripData 返回 null）\n");
        } else {
            Object sup = invoke(trip, "isTripDataSupported", log, "isTripDataSupported");
            sb.append("  isTripDataSupported=").append(sup).append('\n');
            Object driving = invoke(trip, "getLatestDrivingInfo", log, "getLatestDrivingInfo");
            if (driving == null) {
                sb.append("  getLatestDrivingInfo()=null\n");
            } else {
                sb.append("  IDrivingInfo：\n");
                dumpBean(driving, sb, log, "    ");
            }
            Object avg = invoke(trip, "getLatestAvgEnergyInfo", log, "getLatestAvgEnergyInfo");
            if (avg == null) {
                sb.append("  getLatestAvgEnergyInfo()=null\n");
            } else {
                sb.append("  IAvgEnergyInfo：\n");
                dumpBean(avg, sb, log, "    ");
            }
            Integer tripType = intConst(CLS_TRIP_DATA, "TRIP_TYPE_DEFAULT");
            Integer infoDriving = intConst(CLS_TRIP_DATA, "TRIP_INFO_TYPE_DRIVING_INFO");
            Integer infoAvg = intConst(CLS_TRIP_DATA, "TRIP_INFO_TYPE_AVG_ENERGY");
            if (tripType != null && infoDriving != null) {
                Object ti = invokeInt2(trip, "getLatestTripInfo", tripType.intValue(), infoDriving.intValue(), log, "getLatestTripInfo");
                if (ti != null) {
                    sb.append("  ITripInfo(DRIVING_INFO)：\n");
                    dumpBean(ti, sb, log, "    ");
                }
            }
            if (tripType != null && infoAvg != null) {
                Object ti2 = invokeInt2(trip, "getLatestTripInfo", tripType.intValue(), infoAvg.intValue(), log, "getLatestTripInfo");
                if (ti2 != null) {
                    sb.append("  ITripInfo(AVG_ENERGY)：\n");
                    dumpBean(ti2, sb, log, "    ");
                }
            }
        }

        // ---------- 5. ICarInfo 静态信息 ----------
        sb.append("--- ICarInfo 静态信息（油箱容量/限速/车型）---\n");
        Object ci = invoke(iCar, "getCarInfoManager", log, "getCarInfoManager");
        if (ci == null) {
            sb.append("  ICarInfo 不可用\n");
        } else {
            try {
                Object vt = invoke(ci, "getVehicleType", log, "getVehicleType");
                sb.append("  getVehicleType=").append(vt).append('\n');
            } catch (Throwable ignored) {
            }
            readCarInfoFloat(ci, "FLT_INFO_FUEL_CAPACITY", "油箱容量", sb, log);
            readCarInfoFloat(ci, "FLT_INFO_MAX_LIMITED_SPEED", "最高限速", sb, log);
            Integer fuelTypes = intConst(CLS_CAR_INFO, "INT_INFO_FUEL_TYPES");
            if (fuelTypes != null) {
                Object ft = invokeInt1(ci, "getCarInfoInt", fuelTypes.intValue(), log, "getCarInfoInt");
                sb.append("  INT_INFO_FUEL_TYPES=").append(ft).append('\n');
            }
        }

        // ---------- 6. Android CarPropertyManager 兜底 ----------
        sb.append("--- Android CarPropertyManager（标准车辆属性，若可用）---\n");
        sb.append(probeAndroidCarProperties(ctx, log));

        // ---------- 7. 汇总判定 ----------
        sb.append("--- 汇总 ---\n");
        appendSummary(sb, sigs);
        sb.append("说明：油门深度在 ECARX AdaptAPI 公开 jar 中未发现对应传感器/方法；若上方 CarPropertyManager 通道也无该属性，则普通 APK 无法读取油门深度。\n");
        log.i("VEH/INFO", sb.toString());
        return sb.toString();
    }

    private static void appendSummary(StringBuilder sb, List<Sig> sigs) {
        Map<String, String> want = new LinkedHashMap<String, String>();
        want.put("车速", null);
        want.put("发动机转速", null);
        want.put("挡位", null);
        want.put("冷却液温度(水温)", null);
        want.put("续航里程", null);
        want.put("总里程", null);
        want.put("油量(原始)", null);
        want.put("油门深度", "未发现公开接口（AdaptAPI 无对应字段）");
        want.put("油耗", null);
        for (int i = 0; i < sigs.size(); i++) {
            Sig s = sigs.get(i);
            if (want.containsKey(s.label)) {
                want.put(s.label, s.readable ? ("可读 raw=" + (s.event ? s.lastText : String.valueOf(s.last))) : "不可读");
            }
        }
        StringBuilder oil = new StringBuilder();
        String[] oilLabels = new String[]{"瞬时油耗", "平均油耗", "单次点火平均油耗"};
        for (int i = 0; i < sigs.size(); i++) {
            Sig s = sigs.get(i);
            for (int j = 0; j < oilLabels.length; j++) {
                if (oilLabels[j].equals(s.label) && s.readable) {
                    if (oil.length() > 0) oil.append("; ");
                    oil.append(s.label).append("=").append(s.last);
                }
            }
        }
        if (oil.length() > 0) want.put("油耗", "可读 " + oil.toString());
        else if (want.get("油耗") == null) want.put("油耗", "虚拟传感器不可读（另见 ITripData 行程油耗）");
        for (Map.Entry<String, String> e : want.entrySet()) {
            sb.append("  ").append(pad(e.getKey(), 20)).append(" = ").append(e.getValue()).append('\n');
        }
    }

    private static void addSignal(List<Sig> sigs, StringBuilder sb, ProbeLog log, String label,
                                  String cls, String constName, Integer fallback, boolean event) {
        Integer id = intConst(cls, constName);
        String src = cls.endsWith("IVirtualSensor") ? "IVirtualSensor" : "ISensor";
        if (id == null) id = fallback;
        if (id == null) {
            String line = "  跳过 " + label + "：常量 " + constName + " 解析失败且无兜底 ID";
            sb.append(line).append('\n');
            log.w("VEH/INFO", line);
            return;
        }
        Sig s = new Sig(label, id.intValue(), event, src, constName);
        s.readable = true;
        sigs.add(s);
        log.i("VEH/INFO", "信号 " + label + " -> " + constName + "=" + id);
    }

    private static void readCarInfoFloat(Object ci, String constName, String label, StringBuilder sb, ProbeLog log) {
        Integer id = intConst(CLS_CAR_INFO, constName);
        if (id == null) {
            sb.append("  ").append(label).append("：常量 ").append(constName).append(" 解析失败\n");
            return;
        }
        try {
            Method m = AdaptApiProbe.findMethod(ci, "getCarInfoFloat", int.class);
            if (m == null) {
                sb.append("  ").append(label).append("：无 getCarInfoFloat(int)\n");
                return;
            }
            Object v = m.invoke(ci, id);
            String line = "  " + label + "(" + constName + "=" + id + ")=" + v;
            sb.append(line).append('\n');
            log.i("VEH/INFO", line);
        } catch (Throwable t) {
            sb.append("  ").append(label).append(" 读取异常：").append(AdaptApiProbe.rootCause(t)).append('\n');
        }
    }

    /** 通用 Bean getter 输出：调用所有无参 get/is 开头方法（用于 IDrivingInfo / IAvgEnergyInfo / ITripInfo）。 */
    private static void dumpBean(Object bean, StringBuilder sb, ProbeLog log, String indent) {
        if (bean == null) return;
        try {
            Method[] ms = bean.getClass().getMethods();
            int printed = 0;
            for (int i = 0; i < ms.length; i++) {
                Method m = ms[i];
                String n = m.getName();
                if (m.getParameterTypes().length != 0) continue;
                if (!(n.startsWith("get") || n.startsWith("is"))) continue;
                if ("getClass".equals(n)) continue;
                try {
                    Object v = m.invoke(bean);
                    String line = indent + n + "()=" + String.valueOf(v);
                    sb.append(line).append('\n');
                    log.i("VEH/INFO", line);
                    printed++;
                } catch (Throwable ignored) {
                }
            }
            if (printed == 0) sb.append(indent).append("（无可调用 getter）\n");
        } catch (Throwable t) {
            sb.append(indent).append("getter 枚举失败：").append(AdaptApiProbe.rootCause(t)).append('\n');
        }
    }

    // ------------------------------------------------------------------ CarPropertyManager 兜底

    private static String probeAndroidCarProperties(Context ctx, ProbeLog log) {
        StringBuilder sb = new StringBuilder();
        try {
            Class<?> carCls = Class.forName("android.car.Car");
            Object car;
            try {
                Method create = carCls.getMethod("createCar", Context.class);
                car = create.invoke(null, ctx);
            } catch (Throwable t) {
                sb.append("  android.car.Car.createCar(Context) 不可用：").append(AdaptApiProbe.rootCause(t)).append('\n');
                return sb.toString();
            }
            if (car == null) {
                sb.append("  createCar 返回 null\n");
                return sb.toString();
            }
            Object pm = null;
            Method getMgr = AdaptApiProbe.findMethod(car, "getCarManager", String.class);
            if (getMgr != null) {
                try {
                    pm = getMgr.invoke(car, "property");
                } catch (Throwable t) {
                    sb.append("  getCarManager(\"property\") 异常：").append(AdaptApiProbe.rootCause(t)).append('\n');
                }
            }
            if (pm == null) {
                sb.append("  CarPropertyManager 不可用\n");
                return sb.toString();
            }
            sb.append("  CarPropertyManager=").append(pm.getClass().getName()).append('\n');
            Class<?> idsCls;
            try {
                idsCls = Class.forName("android.car.VehiclePropertyIds");
            } catch (Throwable t) {
                sb.append("  android.car.VehiclePropertyIds 不可见，跳过标准属性\n");
                return sb.toString();
            }
            String[] names = new String[]{
                    "PERF_VEHICLE_SPEED", "PERF_VEHICLE_SPEED_DISPLAY", "ENGINE_RPM", "GEAR",
                    "ENGINE_COOLANT_TEMP", "FUEL_LEVEL", "RANGE_REMAINING", "ODOMETER",
                    "INSTANT_FUEL_ECONOMY", "AVG_FUEL_ECONOMY", "EV_BATTERY_LEVEL",
                    "ACCELERATOR_PEDAL_POSITION", "PEDAL_POSITION", "THROTTLE_POSITION"
            };
            for (int i = 0; i < names.length; i++) {
                Integer prop = null;
                try {
                    Field f = idsCls.getField(names[i]);
                    Object v = f.get(null);
                    if (v instanceof Integer) prop = (Integer) v;
                } catch (Throwable ignored) {
                }
                if (prop == null) {
                    sb.append("  ").append(names[i]).append("：常量不存在\n");
                    continue;
                }
                sb.append("  ").append(names[i]).append("(0x").append(Integer.toHexString(prop.intValue())).append(")=")
                        .append(readCarProperty(pm, prop.intValue())).append('\n');
            }
        } catch (Throwable t) {
            sb.append("  android.car 通道不可用：").append(AdaptApiProbe.rootCause(t)).append('\n');
        }
        return sb.toString();
    }

    static String readCarProperty(Object pm, int propId) {
        try {
            Method gp = AdaptApiProbe.findMethod(pm, "getProperty", int.class);
            if (gp != null) {
                Object v = gp.invoke(pm, propId);
                if (v == null) return "null";
                try {
                    Method getValue = AdaptApiProbe.findMethod(v, "getValue");
                    Method getStatus = AdaptApiProbe.findMethod(v, "getStatus");
                    Object val = getValue == null ? v : getValue.invoke(v);
                    Object st = getStatus == null ? null : getStatus.invoke(v);
                    return "value=" + val + (st == null ? "" : " status=" + st);
                } catch (Throwable ignored) {
                    return String.valueOf(v);
                }
            }
            Method gf = AdaptApiProbe.findMethod(pm, "getFloatProperty", int.class);
            if (gf != null) return "float=" + gf.invoke(pm, propId);
            Method gi = AdaptApiProbe.findMethod(pm, "getIntProperty", int.class);
            if (gi != null) return "int=" + gi.invoke(pm, propId);
            return "无可用读取方法（getProperty/getFloatProperty/getIntProperty）";
        } catch (Throwable t) {
            return "异常：" + AdaptApiProbe.rootCause(t);
        }
    }

    // ------------------------------------------------------------------ 基础反射工具

    static Object ensureCar(Context ctx, ProbeLog log) {
        Object car = AdaptApiProbe.sCar;
        if (car == null) {
            try {
                Class<?> cls = Class.forName(AdaptApiProbe.CLS_CAR);
                car = cls.getMethod("create", Context.class).invoke(null, ctx);
                AdaptApiProbe.sCar = car;
                log.i("VEH/INFO", "Car.create() 成功");
            } catch (Throwable t) {
                log.w("VEH/INFO", "Car.create 失败：" + AdaptApiProbe.rootCause(t));
                return null;
            }
        }
        if (car == null) return null;
        try {
            Method connect = AdaptApiProbe.findMethod(car, "connect");
            if (connect != null) connect.invoke(car);
        } catch (Throwable t) {
            log.w("VEH/INFO", "connect() 异常：" + AdaptApiProbe.rootCause(t));
        }
        for (int i = 0; i < 20; i++) {
            if (AdaptApiProbe.getICar(car) != null) break;
            sleep(300);
        }
        return car;
    }

    static Object invoke(Object target, String name, ProbeLog log, String tag) {
        if (target == null) return null;
        try {
            Method m = AdaptApiProbe.findMethod(target, name);
            if (m == null) return null;
            return m.invoke(target);
        } catch (Throwable t) {
            log.w("VEH/INFO", tag + " 异常：" + AdaptApiProbe.rootCause(t));
            return null;
        }
    }

    private static Object invokeInt1(Object target, String name, int arg, ProbeLog log, String tag) {
        if (target == null) return null;
        try {
            Method m = AdaptApiProbe.findMethod(target, name, int.class);
            if (m == null) return null;
            return m.invoke(target, arg);
        } catch (Throwable t) {
            log.w("VEH/INFO", tag + " 异常：" + AdaptApiProbe.rootCause(t));
            return null;
        }
    }

    private static Object invokeInt2(Object target, String name, int a, int b, ProbeLog log, String tag) {
        if (target == null) return null;
        try {
            Method m = AdaptApiProbe.findMethod(target, name, int.class, int.class);
            if (m == null) return null;
            return m.invoke(target, a, b);
        } catch (Throwable t) {
            log.w("VEH/INFO", tag + " 异常：" + AdaptApiProbe.rootCause(t));
            return null;
        }
    }

    static Float readSensorFloat(Object sensor, int id) {
        try {
            Method m = AdaptApiProbe.findMethod(sensor, "getSensorLatestValue", int.class);
            if (m == null) return null;
            Object v = m.invoke(sensor, id);
            if (v instanceof Number) return ((Number) v).floatValue();
            return null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Integer readSensorEvent(Object sensor, int id) {
        try {
            Method m = AdaptApiProbe.findMethod(sensor, "getSensorEvent", int.class);
            if (m == null) return null;
            Object v = m.invoke(sensor, id);
            if (v instanceof Number) return Integer.valueOf(((Number) v).intValue());
            return null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static String readSensorSupported(Object sensor, int id) {
        try {
            Method m = AdaptApiProbe.findMethod(sensor, "isSensorSupported", int.class);
            if (m == null) return "无方法";
            Object v = m.invoke(sensor, id);
            Boolean b = AdaptApiProbe.statusToBool(v);
            return String.valueOf(v) + (b == null ? "" : "(" + b + ")");
        } catch (Throwable t) {
            return "异常:" + AdaptApiProbe.rootCause(t);
        }
    }

    static Integer intConst(String className, String field) {
        try {
            Class<?> c = Class.forName(className);
            Field f = c.getField(field);
            Object v = f.get(null);
            if (v instanceof Integer) return (Integer) v;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String eventLabel(String sensorConst, Integer ev) {
        if (ev == null) return "读不到";
        int v = ev.intValue();
        String[] names;
        if ("SENSOR_TYPE_GEAR".equals(sensorConst)) {
            names = new String[]{"GEAR_PARK", "GEAR_REVERSE", "GEAR_NEUTRAL", "GEAR_DRIVE",
                    "GEAR_FIRST", "GEAR_SECOND", "GEAR_THIRD", "GEAR_FOURTH", "GEAR_FIFTH",
                    "GEAR_SIXTH", "GEAR_SEVENTH", "GEAR_EIGHTH", "GEAR_NINTH", "GEAR_TENTH", "GEAR_UNKNOWN"};
        } else if ("SENSOR_TYPE_IGNITION_STATE".equals(sensorConst)) {
            names = new String[]{"IGNITION_STATE_OFF", "IGNITION_STATE_ACC", "IGNITION_STATE_ON",
                    "IGNITION_STATE_START", "IGNITION_STATE_DRIVING", "IGNITION_STATE_LOCK", "IGNITION_STATE_UNDEFINED"};
        } else if ("SENSOR_TYPE_HANDBRAKE_STATE".equals(sensorConst)) {
            names = new String[]{"HANDBRAKE_STATE_LOCK", "HANDBRAKE_STATE_UNLOCK", "HANDBRAKE_STATE_UNKNOWN"};
        } else {
            return "raw=" + v;
        }
        for (int i = 0; i < names.length; i++) {
            Integer cv = intConst(CLS_SENSOR_EVENT, names[i]);
            if (cv != null && cv.intValue() == v) return names[i] + "(" + v + ")";
        }
        return "未知状态(raw=" + v + ")";
    }

    private static String pad(String s, int width) {
        if (s == null) s = "";
        StringBuilder sb = new StringBuilder(s);
        while (sb.length() < width) sb.append(' ');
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
