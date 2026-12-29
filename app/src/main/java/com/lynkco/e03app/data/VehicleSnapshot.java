package com.lynkco.e03app.data;

import com.lynkco.e03app.car.CarConstants;

/** 车况不可变快照；不可用数值统一使用 NaN / -1，禁止以 0 冒充有效值。 */
public final class VehicleSnapshot {
    public final boolean carConnected;
    public final int driveMode;
    public final int iss;
    public final float speedKph;
    public final float odometerKm;
    public final float fuelL;
    public final float tankCapacityL;
    public final float fuelPercent;
    public final int rangeKm;
    public final long updatedAtMs;
    public final String error;

    public VehicleSnapshot(boolean carConnected, int driveMode, int iss,
                           float speedKph, float odometerKm,
                           float fuelL, float tankCapacityL, float fuelPercent, int rangeKm,
                           long updatedAtMs, String error) {
        this.carConnected = carConnected;
        this.driveMode = driveMode;
        this.iss = iss;
        this.speedKph = speedKph;
        this.odometerKm = odometerKm;
        this.fuelL = fuelL;
        this.tankCapacityL = tankCapacityL;
        this.fuelPercent = fuelPercent;
        this.rangeKm = rangeKm;
        this.updatedAtMs = updatedAtMs;
        this.error = error;
    }

    public static VehicleSnapshot empty(String error) {
        return new VehicleSnapshot(false, CarConstants.MODE_UNKNOWN, CarConstants.ISS_UNKNOWN,
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, -1, 0L, error);
    }

    public VehicleSnapshot withConnection(boolean connected, String newError) {
        return new VehicleSnapshot(connected, driveMode, iss, speedKph, odometerKm,
                fuelL, tankCapacityL, fuelPercent, rangeKm, updatedAtMs, newError);
    }

    public VehicleSnapshot withCore(int newMode, int newIss, float newSpeed, float newOdo,
                                    long newUpdatedAtMs, String newError) {
        return new VehicleSnapshot(true, newMode, newIss, newSpeed, newOdo,
                fuelL, tankCapacityL, fuelPercent, rangeKm, newUpdatedAtMs, newError);
    }

    public VehicleSnapshot withFuel(float newFuelL, float newTankL, float newPercent,
                                    int newRangeKm, long newUpdatedAtMs) {
        return new VehicleSnapshot(carConnected, driveMode, iss, speedKph, odometerKm,
                newFuelL, newTankL, newPercent, newRangeKm,
                Math.max(updatedAtMs, newUpdatedAtMs), error);
    }

    public boolean hasCoreData() {
        return updatedAtMs > 0L && (driveMode != CarConstants.MODE_UNKNOWN
                || iss != CarConstants.ISS_UNKNOWN
                || !Float.isNaN(speedKph) || !Float.isNaN(odometerKm));
    }

    public boolean hasFuelData() {
        return !Float.isNaN(fuelL) || !Float.isNaN(fuelPercent) || rangeKm >= 0;
    }

    public boolean sameCore(VehicleSnapshot other) {
        return other != null
                && carConnected == other.carConnected
                && driveMode == other.driveMode
                && iss == other.iss
                && Float.compare(speedKph, other.speedKph) == 0
                && Float.compare(odometerKm, other.odometerKm) == 0
                && updatedAtMs == other.updatedAtMs
                && (error == null ? other.error == null : error.equals(other.error));
    }
}
