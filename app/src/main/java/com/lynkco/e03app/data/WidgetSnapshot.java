package com.lynkco.e03app.data;

/** 小工具快照；字段与 CONTRACTS 第 5 节 widget_state_json 一致。 */
public final class WidgetSnapshot {
    public static final int VERSION = 1;
    public static final int TYRE_COUNT = 4;

    public final int version;
    public final long updatedAtMs;
    public final boolean carConnected;
    public final boolean serviceAlive;
    public final float speedKph;
    public final int fuelMl;
    public final int tankMl;
    public final int rangeKm;
    public final TyreState[] tyres;

    public WidgetSnapshot(int version, long updatedAtMs, boolean carConnected,
                          boolean serviceAlive, float speedKph, int fuelMl, int tankMl,
                          int rangeKm, TyreState[] tyres) {
        this.version = version;
        this.updatedAtMs = updatedAtMs;
        this.carConnected = carConnected;
        this.serviceAlive = serviceAlive;
        this.speedKph = speedKph;
        this.fuelMl = fuelMl;
        this.tankMl = tankMl;
        this.rangeKm = rangeKm;
        this.tyres = new TyreState[TYRE_COUNT];
        for (int i = 0; i < TYRE_COUNT; i++) {
            TyreState tyre = tyres != null && i < tyres.length ? tyres[i] : null;
            this.tyres[i] = tyre != null ? tyre : TyreState.unknown(i);
        }
    }

    /** 无缓存/缓存损坏/版本不符时的空快照；不伪造有效数据。 */
    public static WidgetSnapshot empty() {
        return new WidgetSnapshot(VERSION, 0L, false, false, Float.NaN, -1, -1, -1, null);
    }

    public TyreState getTyre(int position) {
        if (position < 0 || position >= TYRE_COUNT) {
            return TyreState.unknown(position);
        }
        return tyres[position];
    }
}
