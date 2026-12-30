package com.lynkco.e03app.data;

/** 单轮胎压状态；无数据时使用 SDD 5.8.1 约定的哨兵值。 */
public final class TyreState {
    public static final int PRESSURE_UNKNOWN = -1;
    public static final int TEMPERATURE_UNKNOWN = -128;
    public static final int BATTERY_UNKNOWN = -1;
    public static final int ALARM_NONE = 0;

    public final int position;
    public final String mac;
    public final int pressureKpa;
    public final int temperatureC;
    public final int batteryPct;
    public final int alarm;
    public final int linkState;
    public final long lastSeenAt;

    public TyreState(int position, String mac, int pressureKpa, int temperatureC,
                     int batteryPct, int alarm, int linkState, long lastSeenAt) {
        this.position = position;
        this.mac = mac == null ? "" : mac;
        this.pressureKpa = normalizePressure(pressureKpa);
        this.temperatureC = temperatureC == TEMPERATURE_UNKNOWN
                ? TEMPERATURE_UNKNOWN : temperatureC;
        this.batteryPct = (batteryPct < 0 || batteryPct > 100)
                ? BATTERY_UNKNOWN : batteryPct;
        this.alarm = (alarm < 0 || alarm > 3) ? ALARM_NONE : alarm;
        this.linkState = linkState;
        this.lastSeenAt = lastSeenAt < 0L ? 0L : lastSeenAt;
    }

    /** 压力 <=0、-128 均视为无数据（SRS 5.8.2 / CONTRACTS 第 5 节）。 */
    public static int normalizePressure(int pressureKpa) {
        if (pressureKpa <= 0 || pressureKpa == -128) {
            return PRESSURE_UNKNOWN;
        }
        return pressureKpa;
    }

    public static TyreState unknown(int position) {
        return new TyreState(position, "", PRESSURE_UNKNOWN, TEMPERATURE_UNKNOWN,
                BATTERY_UNKNOWN, ALARM_NONE, 0, 0L);
    }
}
