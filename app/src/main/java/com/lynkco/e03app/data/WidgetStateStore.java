package com.lynkco.e03app.data;

/** 小工具缓存接口；签名与 docs/CONTRACTS.md 第 6 节一致。 */
public interface WidgetStateStore {
    void updateVehicle(VehicleSnapshot snapshot);

    void updateTyres(TyreState[] tyres);

    WidgetSnapshot load();

    void markServiceAlive(boolean alive, long now);
}
