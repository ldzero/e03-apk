package com.lynkco.e03probe;

import android.content.Context;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * v5：剩余油量（油箱实际油量）只读探测。
 *
 * 背景：官方 App 能看到油箱实际剩余油量（升），车机仪表/车机界面只显示剩余续航里程。
 * 本探针只读尝试从车机本地接口拿「油量原始值 + 油箱容量 + 续航 + 油耗」，并给出换算候选：
 *   1. ECARX ISensor.SENSOR_TYPE_FUEL_LEVEL（兜底 1050112）原始值与 supported 状态；
 *   2. ECARX ICarInfo.FLT_INFO_FUEL_CAPACITY（油箱容量 L）；
 *   3. ECARX ISensor 续航（ENDURANCE_MILEAGE / POTENTIAL_ENDURANCE_MILEAGE）与
 *      IVirtualSensor 瞬时/平均/单次点火油耗、ITripData 行程油耗（用于交叉估算剩余升数）；
 *   4. Android 标准 CarPropertyManager：FUEL_LEVEL / INFO_FUEL_CAPACITY / RANGE_REMAINING 等。
 *
 * 换算候选仅作参考（原始值单位/缩放需与仪表和官方 App 对照）：
 *   - 若原始值在 0~100：按百分比 → 容量 × raw / 100
 *   - 若原始值在 0~1：按比例 → 容量 × raw
 *   - 若原始值 > 1：按直接升数 → raw（同时保留百分比候选）
 *   - 交叉估算：续航(km) × 平均油耗(L/100km) / 100
 *
 * 官方 App 的剩余油量很可能来自 T-Box / 云端 TSP，而非车机本地 CAN 通道；
 * 若本地 SENSOR_TYPE_FUEL_LEVEL 不可读或为 0/-1，本探针会在判定中明确说明。
 */
final class FuelProbe {
    private static final String CLS_SENSOR = "com.ecarx.xui.adaptapi.car.sensor.ISensor";
    private static final String CLS_VIRTUAL_SENSOR = "com.ecarx.xui.adaptapi.car.sensor.IVirtualSensor";
    private static final String CLS_CAR_INFO = "com.ecarx.xui.adaptapi.car.base.ICarInfo";

    private FuelProbe() {}

    static String inspect(Context ctx, ProbeLog log) {
        log.i("FUEL", "=== 剩余油量（油箱实际油量）只读探测 ===");
        StringBuilder sb = new StringBuilder("剩余油量（油箱实际油量）只读探测\n");

        Object car = VehicleInfoProbe.ensureCar(ctx, log);
        Object iCar = car == null ? null : AdaptApiProbe.getICar(car);
        if (iCar == null) {
            String msg = "ECARX Car/ICar 不可用，无法读取本地油量接口";
            sb.append(msg).append('\n');
            log.w("FUEL", msg);
            return sb.toString();
        }

        // ---------- 1. 油量原始值 ----------
        Object sensor = VehicleInfoProbe.invoke(iCar, "getSensorManager", log, "getSensorManager");
        Integer fuelId = VehicleInfoProbe.intConst(CLS_SENSOR, "SENSOR_TYPE_FUEL_LEVEL");
        if (fuelId == null) fuelId = Integer.valueOf(1050112);
        Float fuelRaw = null;
        if (sensor == null) {
            sb.append("ISensor 句柄不可用（getSensorManager 返回 null）\n");
        } else {
            fuelRaw = VehicleInfoProbe.readSensorFloat(sensor, fuelId.intValue());
            String sup = VehicleInfoProbe.readSensorSupported(sensor, fuelId.intValue());
            String line = "油量原始值 [SENSOR_TYPE_FUEL_LEVEL=" + fuelId + "] raw=" + fuelRaw + " supported=" + sup;
            sb.append(line).append('\n');
            log.i("FUEL", line);
        }

        // ---------- 2. 油箱容量 ----------
        float cap = Float.NaN;
        Object ci = VehicleInfoProbe.invoke(iCar, "getCarInfoManager", log, "getCarInfoManager");
        Integer capId = VehicleInfoProbe.intConst(CLS_CAR_INFO, "FLT_INFO_FUEL_CAPACITY");
        if (ci != null && capId != null) {
            Float c = carInfoFloat(ci, capId.intValue());
            if (c != null) cap = c.floatValue();
            String line = "油箱容量 [FLT_INFO_FUEL_CAPACITY=" + capId + "]=" + c + " L";
            sb.append(line).append('\n');
            log.i("FUEL", line);
        } else {
            sb.append("油箱容量：ICarInfo/FLT_INFO_FUEL_CAPACITY 不可用\n");
        }

        // ---------- 3. 续航与油耗（交叉估算） ----------
        float range = Float.NaN;
        float rangePotential = Float.NaN;
        float insFuel = Float.NaN;
        float avgFuel = Float.NaN;
        float oneIgnFuel = Float.NaN;
        if (sensor != null) {
            Integer endId = VehicleInfoProbe.intConst(CLS_SENSOR, "SENSOR_TYPE_ENDURANCE_MILEAGE");
            if (endId == null) endId = Integer.valueOf(1050624);
            Float r = VehicleInfoProbe.readSensorFloat(sensor, endId.intValue());
            if (r != null) range = r.floatValue();
            String line = "续航 [SENSOR_TYPE_ENDURANCE_MILEAGE=" + endId + "] raw=" + r;
            sb.append(line).append('\n');
            log.i("FUEL", line);

            Integer potId = VehicleInfoProbe.intConst(CLS_VIRTUAL_SENSOR, "TYPE_POTENTIAL_ENDURANCE_MILEAGE");
            if (potId == null) potId = Integer.valueOf(4211456);
            Float rp = VehicleInfoProbe.readSensorFloat(sensor, potId.intValue());
            if (rp != null) rangePotential = rp.floatValue();
            sb.append("潜在续航 [TYPE_POTENTIAL_ENDURANCE_MILEAGE=").append(potId).append("] raw=").append(rp).append('\n');

            Integer insId = VehicleInfoProbe.intConst(CLS_VIRTUAL_SENSOR, "TYPE_INS_FUEL_CONSUMPTION");
            if (insId != null) {
                Float f = VehicleInfoProbe.readSensorFloat(sensor, insId.intValue());
                if (f != null) insFuel = f.floatValue();
                sb.append("瞬时油耗 [TYPE_INS_FUEL_CONSUMPTION=").append(insId).append("] raw=").append(f).append('\n');
            }
            Integer avgId = VehicleInfoProbe.intConst(CLS_VIRTUAL_SENSOR, "TYPE_AVG_FUEL_CONSUMPTION");
            if (avgId != null) {
                Float f = VehicleInfoProbe.readSensorFloat(sensor, avgId.intValue());
                if (f != null) avgFuel = f.floatValue();
                sb.append("平均油耗 [TYPE_AVG_FUEL_CONSUMPTION=").append(avgId).append("] raw=").append(f).append('\n');
            }
            Integer oneId = VehicleInfoProbe.intConst(CLS_VIRTUAL_SENSOR, "TYPE_AVG_FUEL_CONSUMPTION_ONE_IGNITION");
            if (oneId != null) {
                Float f = VehicleInfoProbe.readSensorFloat(sensor, oneId.intValue());
                if (f != null) oneIgnFuel = f.floatValue();
                sb.append("单次点火平均油耗 [TYPE_AVG_FUEL_CONSUMPTION_ONE_IGNITION=").append(oneId).append("] raw=").append(f).append('\n');
            }
        }
        // ITripData 行程油耗
        Object hev = VehicleInfoProbe.invoke(iCar, "getHevManager", log, "getHevManager");
        Object trip = hev == null ? null : VehicleInfoProbe.invoke(hev, "getTripData", log, "getTripData");
        if (trip != null) {
            Object driving = VehicleInfoProbe.invoke(trip, "getLatestDrivingInfo", log, "getLatestDrivingInfo");
            if (driving != null) {
                Object v = VehicleInfoProbe.invoke(driving, "getTripFuelConsumption", log, "getTripFuelConsumption");
                sb.append("行程油耗 [getTripFuelConsumption]=").append(v).append('\n');
                if (v instanceof Number) {
                    float tv = ((Number) v).floatValue();
                    if (Float.isNaN(avgFuel) || avgFuel == 0f) avgFuel = tv;
                }
            }
            Object avg = VehicleInfoProbe.invoke(trip, "getLatestAvgEnergyInfo", log, "getLatestAvgEnergyInfo");
            if (avg != null) {
                Object v = VehicleInfoProbe.invoke(avg, "getAvgFuelConsumption", log, "getAvgFuelConsumption");
                sb.append("累计平均油耗 [getAvgFuelConsumption]=").append(v).append('\n');
                if (v instanceof Number) {
                    float tv = ((Number) v).floatValue();
                    if (tv > 0f && (Float.isNaN(avgFuel) || avgFuel == 0f)) avgFuel = tv;
                }
            }
        }

        // ---------- 4. 换算候选 ----------
        sb.append("--- 换算候选（仅参考，单位/缩放需与仪表、官方 App 对照）---\n");
        if (fuelRaw == null || Float.isNaN(fuelRaw.floatValue())) {
            sb.append("  油量原始值不可读（null/NaN），无法换算本地剩余升数\n");
        } else {
            float raw = fuelRaw.floatValue();
            if (raw < 0f) {
                sb.append("  油量原始值=").append(raw).append("（负值/无效，接口未返回有效油量）\n");
            } else {
                if (!Float.isNaN(cap) && cap > 0f) {
                    boolean capMilli = cap > 200f; // 实测 E03：55 L 上报为 55000（mL）
                    float capL = capMilli ? cap / 1000f : cap;
                    if (capMilli) {
                        float rawL = raw / 1000f;
                        float pct = raw / cap * 100f;
                        sb.append("  按 mL 解释（容量 ").append(round2(cap)).append(" mL = ").append(round2(capL))
                                .append(" L）：剩余 ").append(round2(rawL)).append(" L，占容量 ").append(round2(pct)).append("%\n");
                    } else if (raw >= 0f && raw <= 1f) {
                        sb.append("  按比例(0~1)解释：").append(round2(capL)).append(" L × ").append(raw)
                                .append(" = ").append(round2(capL * raw)).append(" L\n");
                    } else if (raw >= 0f && raw <= 100f) {
                        sb.append("  按百分比(0~100)解释：").append(round2(capL)).append(" L × ").append(raw)
                                .append(" / 100 = ").append(round2(capL * raw / 100f)).append(" L\n");
                        sb.append("  或按直接升数解释：").append(round2(raw)).append(" L（容量 ").append(round2(capL)).append(" L）\n");
                    } else {
                        sb.append("  按直接升数解释：").append(round2(raw)).append(" L（容量 ").append(round2(capL)).append(" L）\n");
                        sb.append("  若数值明显大于容量，可能为 mL 或其他缩放，请与官方 App 对照\n");
                    }
                } else {
                    sb.append("  油箱容量不可用，无法把原始值换算为升数；原始值=").append(raw).append('\n');
                }
            }
        }
        if (!Float.isNaN(range) && range > 0f && !Float.isNaN(avgFuel) && avgFuel > 0f) {
            sb.append("  续航×平均油耗估算：").append(range).append(" km × ").append(avgFuel)
                    .append(" L/100km / 100 = ").append(round2(range * avgFuel / 100f)).append(" L\n");
        }
        if (!Float.isNaN(range) && range > 0f && !Float.isNaN(oneIgnFuel) && oneIgnFuel > 0f) {
            sb.append("  续航×单次点火油耗估算：").append(round2(range * oneIgnFuel / 100f)).append(" L\n");
        }

        // ---------- 5. Android CarPropertyManager 兜底 ----------
        sb.append("--- Android CarPropertyManager（FUEL_LEVEL / INFO_FUEL_CAPACITY / RANGE_REMAINING 等）---\n");
        sb.append(probeCarProperties(ctx));

        // ---------- 6. 判定 ----------
        sb.append("--- 判定 ---\n");
        boolean rawOk = fuelRaw != null && !Float.isNaN(fuelRaw.floatValue()) && fuelRaw.floatValue() >= 0f;
        sb.append("  本地油量原始值可读=").append(rawOk ? "是" : "否").append('\n');
        sb.append("  油箱容量可读=").append((!Float.isNaN(cap) && cap > 0f) ? "是" : "否").append('\n');
        if (rawOk) {
            if (!Float.isNaN(cap) && cap > 0f) {
                boolean capMilli = cap > 200f;
                float rawV = fuelRaw.floatValue();
                if (capMilli) {
                    sb.append("  本地换算：剩余约 ").append(round2(rawV / 1000f)).append(" L / 油箱 ")
                            .append(round2(cap / 1000f)).append(" L（占 ").append(round2(rawV / cap * 100f)).append("%）\n");
                } else if (rawV > 1f && rawV <= cap * 1.2f) {
                    sb.append("  本地换算：剩余约 ").append(round2(rawV)).append(" L / 油箱 ")
                            .append(round2(cap)).append(" L（占 ").append(round2(rawV / cap * 100f)).append("%）\n");
                }
            }
            sb.append("  结论：车机本地 ISensor 已返回油量原始值，可按上方候选换算剩余升数；请与官方 App 显示的升数对照确定正确缩放。\n");
        } else {
            sb.append("  结论：车机本地 SENSOR_TYPE_FUEL_LEVEL 未返回有效值；官方 App 的油箱剩余升数很可能来自 T-Box/云端 TSP，"
                    + "普通 APK 仅靠车机本地接口可能拿不到实际升数（可看上方 CarPropertyManager 是否有 FUEL_LEVEL）。\n");
        }
        log.i("FUEL", sb.toString());
        return sb.toString();
    }

    private static Float carInfoFloat(Object ci, int id) {
        try {
            Method m = AdaptApiProbe.findMethod(ci, "getCarInfoFloat", int.class);
            if (m == null) return null;
            Object v = m.invoke(ci, id);
            if (v instanceof Number) return Float.valueOf(((Number) v).floatValue());
            return null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String probeCarProperties(Context ctx) {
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
            Class<?> idsCls;
            try {
                idsCls = Class.forName("android.car.VehiclePropertyIds");
            } catch (Throwable t) {
                sb.append("  android.car.VehiclePropertyIds 不可见，跳过标准属性\n");
                return sb.toString();
            }
            String[] names = new String[]{
                    "FUEL_LEVEL", "INFO_FUEL_CAPACITY", "FUEL_CAPACITY", "RANGE_REMAINING",
                    "FUEL_LEVEL_LOW", "INSTANT_FUEL_ECONOMY", "AVG_FUEL_ECONOMY"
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
                        .append(VehicleInfoProbe.readCarProperty(pm, prop.intValue())).append('\n');
            }
        } catch (Throwable t) {
            sb.append("  android.car 通道不可用：").append(AdaptApiProbe.rootCause(t)).append('\n');
        }
        return sb.toString();
    }

    private static String round2(float v) {
        return String.valueOf(Math.round(v * 100f) / 100f);
    }
}
