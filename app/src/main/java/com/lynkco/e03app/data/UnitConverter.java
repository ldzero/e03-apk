package com.lynkco.e03app.data;

/** 油量/续航换算与非法值过滤；纯 JVM 可测。 */
public final class UnitConverter {
    public static final float DEFAULT_TANK_CAPACITY_L = 55.0f;
    public static final float LOW_FUEL_RANGE_GUARD_L = 5.0f;

    private UnitConverter() {
    }

    /** 将传感器 mL 转为 L；非法值返回 NaN。 */
    public static float mLToL(float rawMl) {
        if (Float.isNaN(rawMl) || Float.isInfinite(rawMl) || rawMl < 0f) {
            return Float.NaN;
        }
        return rawMl / 1000.0f;
    }

    /** 优先使用 ICarInfo 容量（mL），不可用时使用配置值，再兜底 55L。 */
    public static float resolveTankCapacityL(Float carInfoMl, float configuredL) {
        if (carInfoMl != null && !Float.isNaN(carInfoMl) && !Float.isInfinite(carInfoMl)
                && carInfoMl.floatValue() > 0f) {
            float liters = mLToL(carInfoMl.floatValue());
            if (!Float.isNaN(liters) && liters > 0f) {
                return liters;
            }
        }
        if (!Float.isNaN(configuredL) && !Float.isInfinite(configuredL)
                && configuredL >= 20.0f && configuredL <= 120.0f) {
            return configuredL;
        }
        return DEFAULT_TANK_CAPACITY_L;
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
}
