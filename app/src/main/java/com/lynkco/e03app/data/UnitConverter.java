package com.lynkco.e03app.data;

import java.util.Locale;

/** 油量/续航、胎压单位换算与非法值过滤；纯 JVM 可测。 */
public final class UnitConverter {
    public static final float DEFAULT_TANK_CAPACITY_L = 50.0f;
    public static final float TANK_CAPACITY_MIN_L = 40.0f;
    public static final float TANK_CAPACITY_MAX_L = 80.0f;
    public static final float LOW_FUEL_RANGE_GUARD_L = 5.0f;
    public static final float KPA_PER_BAR = 100.0f;
    public static final float PSI_PER_BAR = 14.5038f;
    public static final String PRESSURE_PLACEHOLDER = "--";

    private UnitConverter() {
    }

    /** 将传感器 mL 转为 L；非法值返回 NaN。 */
    public static float mLToL(float rawMl) {
        if (Float.isNaN(rawMl) || Float.isInfinite(rawMl) || rawMl < 0f) {
            return Float.NaN;
        }
        return rawMl / 1000.0f;
    }

    /**
     * 油箱容量优先级：userOverride=true 时用户标定值优先（忽略 ICarInfo，默认 50L）；
     * 否则优先 ICarInfo 容量（mL），不可用再回退标定值，最后兜底 50L。
     */
    public static float resolveTankCapacityL(Float carInfoMl, float configuredL,
                                             boolean userOverride) {
        if (userOverride) {
            return isValidTankConfig(configuredL) ? configuredL : DEFAULT_TANK_CAPACITY_L;
        }
        if (carInfoMl != null && !Float.isNaN(carInfoMl) && !Float.isInfinite(carInfoMl)
                && carInfoMl.floatValue() > 0f) {
            float liters = mLToL(carInfoMl.floatValue());
            if (!Float.isNaN(liters) && liters > 0f) {
                return liters;
            }
        }
        if (isValidTankConfig(configuredL)) {
            return configuredL;
        }
        return DEFAULT_TANK_CAPACITY_L;
    }

    private static boolean isValidTankConfig(float configuredL) {
        return !Float.isNaN(configuredL) && !Float.isInfinite(configuredL)
                && configuredL >= TANK_CAPACITY_MIN_L && configuredL <= TANK_CAPACITY_MAX_L;
    }

    public static float computeFuelPercent(float fuelL, float tankL) {
        if (Float.isNaN(fuelL) || Float.isInfinite(fuelL) || fuelL < 0f
                || Float.isNaN(tankL) || Float.isInfinite(tankL) || tankL <= 0f) {
            return Float.NaN;
        }
        float percent = fuelL / tankL * 100.0f;
        if (percent < 0f) {
            return 0f;
        }
        if (percent > 100f) {
            return 100.0f;
        }
        return percent;
    }

    /**
     * 续航 0 处理：油量 > 5L 时续航 0 视为不可用（-1），不得显示 0 km 冒充有效。
     */
    public static int normalizeRangeKm(Float rawRangeKm, float fuelL) {
        if (rawRangeKm == null || Float.isNaN(rawRangeKm) || Float.isInfinite(rawRangeKm)
                || rawRangeKm.floatValue() < 0f) {
            return -1;
        }
        float raw = rawRangeKm.floatValue();
        boolean fuelKnown = !Float.isNaN(fuelL) && !Float.isInfinite(fuelL);
        if (raw == 0f && (!fuelKnown || fuelL > LOW_FUEL_RANGE_GUARD_L)) {
            return -1;
        }
        return Math.round(raw);
    }

    public static float round1(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return Float.NaN;
        }
        return Math.round(value * 10.0f) / 10.0f;
    }

    // ---- 胎压单位换算（SDD 5.8.3；压力 <=0 / -128 视为无数据）----

    /** kPa → bar；无数据（<=0）返回 NaN。 */
    public static float kpaToBar(int kpa) {
        if (kpa <= 0) {
            return Float.NaN;
        }
        return kpa / KPA_PER_BAR;
    }

    /** kPa → psi；无数据（<=0）返回 NaN。 */
    public static float kpaToPsi(int kpa) {
        if (kpa <= 0) {
            return Float.NaN;
        }
        return kpa / KPA_PER_BAR * PSI_PER_BAR;
    }

    /** bar → kPa；非法或 <=0 返回 NaN。 */
    public static float barToKpa(float bar) {
        if (Float.isNaN(bar) || Float.isInfinite(bar) || bar <= 0f) {
            return Float.NaN;
        }
        return bar * KPA_PER_BAR;
    }

    /**
     * 胎压展示统一入口：无数据（<=0/-128）返回 "--"；单位 bar/psi/kpa（大小写不敏感，
     * 空或非法回退 bar）；bar/psi 固定 1 位小数，kpa 输出整数。
     */
    public static String formatPressure(int kpa, String unit) {
        if (kpa <= 0) {
            return PRESSURE_PLACEHOLDER;
        }
        String normalized = unit == null ? AppPrefs.UNIT_BAR : unit.trim().toLowerCase(Locale.ROOT);
        if (AppPrefs.UNIT_KPA.equals(normalized)) {
            return String.valueOf(kpa);
        }
        if (AppPrefs.UNIT_PSI.equals(normalized)) {
            return format1(kpaToPsi(kpa));
        }
        return format1(kpaToBar(kpa));
    }

    private static String format1(float value) {
        return String.format(Locale.US, "%.1f", value);
    }
}
