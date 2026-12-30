package com.lynkco.e03app.data;

/**
 * S3-4 小工具推送节流策略纯逻辑（SDD 5.9.3/5.6）：
 * 胎压变化 1000ms 节流；油量变化 >0.5L 立即推送，否则 30s 节流。
 * 只做推送决策，不接触 Handler/AppWidget/缓存写入。
 */
public final class WidgetPublishPolicy {
    public static final long TYRE_MIN_INTERVAL_MS = 1000L;
    public static final long VEHICLE_MIN_INTERVAL_MS = 30000L;
    public static final float FUEL_IMMEDIATE_DELTA_L = 0.5f;

    private boolean tyrePublished;
    private long lastTyrePublishAtMs;
    private boolean vehiclePublished;
    private long lastVehiclePublishAtMs;
    private float lastPublishedFuelL = Float.NaN;

    /** 胎压变化：首次立即；距上次胎压推送 >=1000ms 才放行。 */
    public synchronized boolean onTyreChanged(long nowMs) {
        if (!tyrePublished || isDue(nowMs, lastTyrePublishAtMs, TYRE_MIN_INTERVAL_MS)) {
            tyrePublished = true;
            lastTyrePublishAtMs = nowMs;
            return true;
        }
        return false;
    }

    /**
     * 车况/油量变化：首次立即；油量与上次推送基准差 >0.5L 立即放行；
     * 否则距上次车况推送 >=30s 才放行；油量不可用（NaN/Infinite/负值）按时间节流。
     */
    public synchronized boolean onVehicleChanged(long nowMs, float fuelL) {
        if (!vehiclePublished) {
            markVehiclePublished(nowMs, fuelL);
            return true;
        }
        if (isValidFuel(fuelL) && isValidFuel(lastPublishedFuelL)
                && Math.abs(fuelL - lastPublishedFuelL) > FUEL_IMMEDIATE_DELTA_L) {
            markVehiclePublished(nowMs, fuelL);
            return true;
        }
        if (isDue(nowMs, lastVehiclePublishAtMs, VEHICLE_MIN_INTERVAL_MS)) {
            markVehiclePublished(nowMs, fuelL);
            return true;
        }
        return false;
    }

    /**
     * 外部因服务状态/连接变化等强制推送车况后，同步节流时间与油量基准，
     * 避免随后 30s 内真实油量变化被误抑制。
     */
    public synchronized void markPublished(long nowMs, float fuelL) {
        markVehiclePublished(nowMs, fuelL);
    }

    private void markVehiclePublished(long nowMs, float fuelL) {
        vehiclePublished = true;
        lastVehiclePublishAtMs = nowMs;
        lastPublishedFuelL = isValidFuel(fuelL) ? fuelL : Float.NaN;
    }

    private static boolean isDue(long nowMs, long lastMs, long intervalMs) {
        if (nowMs < lastMs) {
            return true;
        }
        return nowMs - lastMs >= intervalMs;
    }

    private static boolean isValidFuel(float fuelL) {
        return !Float.isNaN(fuelL) && !Float.isInfinite(fuelL) && fuelL >= 0f;
    }
}
