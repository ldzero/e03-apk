package com.lynkco.e03app.car;

import com.lynkco.e03app.data.UnitConverter;
import com.lynkco.e03app.util.AppLog;

/** 读取 ICarInfo 油箱容量（单位 mL，实测 55000 -> 55L），支持用户标定优先与 50L 兜底。 */
public class CarInfoReader {
    private final CarGateway gateway;

    public CarInfoReader(CarGateway gateway) {
        if (gateway == null) {
            throw new IllegalArgumentException("gateway == null");
        }
        this.gateway = gateway;
    }

    /** 返回油箱容量 mL；不可用/非法返回 null。 */
    public Float readTankCapacityMl() {
        try {
            Float raw = gateway.readCarInfo(CarConstants.INFO_FUEL_CAPACITY);
            if (raw == null) {
                AppLog.w(AppLog.TAG_CAR, "ICarInfo 油箱容量不可用");
                return null;
            }
            float value = raw.floatValue();
            if (Float.isNaN(value) || Float.isInfinite(value) || value <= 0f) {
                AppLog.w(AppLog.TAG_CAR, "ICarInfo 油箱容量非法: " + value);
                return null;
            }
            return raw;
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_CAR, "读取油箱容量异常: " + e.getClass().getSimpleName());
            return null;
        }
    }

    public float readTankCapacityL(float configuredL, boolean userOverride) {
        if (userOverride) {
            float capacityL = UnitConverter.resolveTankCapacityL(null, configuredL, true);
            AppLog.i(AppLog.TAG_CAR, "油箱容量使用用户标定 " + capacityL
                    + "L（覆盖开关开，忽略 ICarInfo）");
            return capacityL;
        }
        Float rawMl = readTankCapacityMl();
        float capacityL = UnitConverter.resolveTankCapacityL(rawMl, configuredL, false);
        if (rawMl == null) {
            AppLog.w(AppLog.TAG_CAR, "油箱容量使用兜底值 " + capacityL + "L");
        }
        return capacityL;
    }
}
