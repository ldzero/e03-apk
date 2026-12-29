package com.lynkco.e03app.car;

/** 车控只读网关接口；方法签名与 docs/CONTRACTS.md 第 6 节一致。 */
public interface CarGateway {
    void connect();

    void disconnect();

    boolean isConnected();

    Integer readFunction(int func);

    boolean writeFunction(int func, int value);

    Float readSensor(int sensorType);

    Float readCarInfo(int infoId);

    void registerFunctionWatcher(FunctionWatcher watcher);

    void unregisterFunctionWatcher(FunctionWatcher watcher);
}

/** 功能值变化回调；当前阶段仅由 CarRepository 使用。 */
interface FunctionWatcher {
    void onFunctionChanged(int func, int zone, int value);
}
