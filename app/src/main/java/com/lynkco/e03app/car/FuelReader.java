package com.lynkco.e03app.car;

import com.lynkco.e03app.data.UnitConverter;
import com.lynkco.e03app.util.AppLog;
import com.lynkco.e03app.util.Clock;

/**
 * 油量/续航/总里程读取：容量支持用户标定优先（默认 50L 覆盖 ICarInfo；关闭覆盖后回退 ICarInfo 优先），
 * 失败保留上次有效值与各自时间戳，不填 0 冒充有效。
 */
public class FuelReader {
    public static final class Reading {
        public final float fuelL;
        public final float tankCapacityL;
        public final float fuelPercent;
        public final int rangeKm;
        public final float odometerKm;
        public final long fuelUpdatedAtMs;
        public final long rangeUpdatedAtMs;
        public final long odometerUpdatedAtMs;
        public final long updatedAtMs;
        public final long attemptedAtMs;
        public final String error;

        Reading(float fuelL, float tankCapacityL, float fuelPercent, int rangeKm,
                float odometerKm, long fuelUpdatedAtMs, long rangeUpdatedAtMs,
                long odometerUpdatedAtMs, long updatedAtMs, long attemptedAtMs, String error) {
            this.fuelL = fuelL;
            this.tankCapacityL = tankCapacityL;
            this.fuelPercent = fuelPercent;
            this.rangeKm = rangeKm;
            this.odometerKm = odometerKm;
            this.fuelUpdatedAtMs = fuelUpdatedAtMs;
            this.rangeUpdatedAtMs = rangeUpdatedAtMs;
            this.odometerUpdatedAtMs = odometerUpdatedAtMs;
            this.updatedAtMs = updatedAtMs;
            this.attemptedAtMs = attemptedAtMs;
            this.error = error;
        }
    }

    private final CarGateway gateway;
    private final Clock clock;
    private final CarInfoReader infoReader;
    private float configuredTankL;
    private boolean tankOverrideEnabled;

    private float lastFuelL = Float.NaN;
    private float lastTankL = Float.NaN;
    private float lastPercent = Float.NaN;
    private int lastRangeKm = -1;
    private float lastOdoKm = Float.NaN;
    private long lastFuelAtMs;
    private long lastRangeAtMs;
    private long lastOdoAtMs;
    private long lastUpdatedAtMs;
    private long lastAttemptedAtMs;
    private String lastError;

    public FuelReader(CarGateway gateway, Clock clock) {
        this(gateway, clock, UnitConverter.DEFAULT_TANK_CAPACITY_L, true);
    }

    public FuelReader(CarGateway gateway, Clock clock, float configuredTankL) {
        this(gateway, clock, configuredTankL, true);
    }

    public FuelReader(CarGateway gateway, Clock clock, float configuredTankL,
                      boolean tankOverrideEnabled) {
        if (gateway == null) {
            throw new IllegalArgumentException("gateway == null");
        }
        if (clock == null) {
            throw new IllegalArgumentException("clock == null");
        }
        this.gateway = gateway;
        this.clock = clock;
        this.configuredTankL = configuredTankL;
        this.tankOverrideEnabled = tankOverrideEnabled;
        this.infoReader = new CarInfoReader(gateway);
    }

    /** 更新油箱标定值与覆盖开关；配置变化时重置容量缓存以便下次刷新重算百分比。 */
    public synchronized void setTankConfig(float configuredTankL, boolean overrideEnabled) {
        if (Float.compare(this.configuredTankL, configuredTankL) == 0
                && this.tankOverrideEnabled == overrideEnabled) {
            return;
        }
        this.configuredTankL = configuredTankL;
        this.tankOverrideEnabled = overrideEnabled;
        this.lastTankL = Float.NaN;
        this.lastPercent = Float.NaN;
        AppLog.i(AppLog.TAG_CAR, "油箱容量配置变更: " + configuredTankL
                + "L override=" + overrideEnabled);
    }

    /** 刷新一次；保留失败项的上次有效值与时间。 */
    public synchronized Reading refresh() {
        long now = clock.now();
        lastAttemptedAtMs = now;
        boolean anySuccess = false;
        if (!gateway.isConnected()) {
            lastError = "未连接";
            return snapshot();
        }

        if (Float.isNaN(lastTankL)) {
            float capacity = infoReader.readTankCapacityL(configuredTankL, tankOverrideEnabled);
            if (!Float.isNaN(capacity) && capacity > 0f) {
                lastTankL = capacity;
                AppLog.i(AppLog.TAG_CAR, "油箱容量=" + capacity + "L override="
                        + tankOverrideEnabled);
            }
        }

        Float rawFuel = safeReadSensor(CarConstants.SENSOR_FUEL_LEVEL);
        if (rawFuel != null) {
            float liters = UnitConverter.mLToL(rawFuel.floatValue());
            if (!Float.isNaN(liters)) {
                lastFuelL = liters;
                lastFuelAtMs = now;
                anySuccess = true;
            } else {
                AppLog.w(AppLog.TAG_CAR, "油量非法原值=" + rawFuel);
            }
        }

        if (!Float.isNaN(lastFuelL) && !Float.isNaN(lastTankL)) {
            lastPercent = UnitConverter.computeFuelPercent(lastFuelL, lastTankL);
        }

        Float rawRange = safeReadSensor(CarConstants.SENSOR_ENDURANCE);
        if (rawRange != null) {
            int range = UnitConverter.normalizeRangeKm(rawRange, lastFuelL);
            if (rawRange.floatValue() == 0f && range < 0) {
                AppLog.w(AppLog.TAG_CAR, "续航原始值为 0 且油量=" + lastFuelL
                        + "L，按不可用处理");
            }
            if (range >= 0) {
                lastRangeAtMs = now;
                anySuccess = true;
            }
            lastRangeKm = range;
        }

        Float rawOdo = safeReadSensor(CarConstants.SENSOR_ODOMETER);
        if (rawOdo != null) {
            float odo = rawOdo.floatValue();
            if (!Float.isNaN(odo) && !Float.isInfinite(odo) && odo >= 0f) {
                lastOdoKm = UnitConverter.round1(odo);
                lastOdoAtMs = now;
                anySuccess = true;
            } else {
                AppLog.w(AppLog.TAG_CAR, "总里程非法原值=" + rawOdo);
            }
        }

        if (anySuccess) {
            lastUpdatedAtMs = now;
            lastError = null;
        } else {
            lastError = "读取失败";
        }
        return snapshot();
    }

    public synchronized Reading getReading() {
        return snapshot();
    }

    private Reading snapshot() {
        return new Reading(lastFuelL, lastTankL, lastPercent, lastRangeKm, lastOdoKm,
                lastFuelAtMs, lastRangeAtMs, lastOdoAtMs, lastUpdatedAtMs,
                lastAttemptedAtMs, lastError);
    }

    private Float safeReadSensor(int sensorType) {
        try {
            return gateway.readSensor(sensorType);
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_CAR, "读取传感器异常 id=" + sensorType + ": "
                    + e.getClass().getSimpleName());
            return null;
        }
    }
}
