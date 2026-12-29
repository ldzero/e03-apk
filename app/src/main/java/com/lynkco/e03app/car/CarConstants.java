package com.lynkco.e03app.car;

/** 车控常量；数值与 docs/CONTRACTS.md 第 2 节保持一致。 */
public final class CarConstants {
    // 功能号
    public static final int FUNC_DRIVE_MODE = 570491136;
    public static final int FUNC_ENGINE_STOP_START = 537002240;

    // 驾驶模式
    public static final int MODE_ECO = 570491137;
    public static final int MODE_COMFORT = 570491138;
    public static final int MODE_SPORT = 570491139;
    public static final int MODE_UNKNOWN = -1;

    // 传感器
    public static final int SENSOR_CAR_SPEED = 1048832;
    public static final int SENSOR_FUEL_LEVEL = 1050112;
    public static final int SENSOR_ENDURANCE = 1050624;
    public static final int SENSOR_ODOMETER = 1050368;
    public static final int SENSOR_AMBIENT_TEMP = 1051392;

    // ICarInfo
    public static final int INFO_FUEL_CAPACITY = 2097408;

    // ISS 合法值
    public static final int ISS_OFF = 0;
    public static final int ISS_ON = 1;
    public static final int ISS_UNKNOWN = -1;

    // 反射入口（探针 v9 实测）
    public static final String CLS_CAR = "com.ecarx.xui.adaptapi.car.Car";
    public static final String CLS_ICAR_FUNCTION = "com.ecarx.xui.adaptapi.car.base.ICarFunction";
    public static final String CLS_CONNECT_WATCHER =
            "com.ecarx.xui.adaptapi.binder.IConnectable$IConnectWatcher";
    public static final String CLS_FUNCTION_WATCHER =
            "com.ecarx.xui.adaptapi.car.base.ICarFunction$IFunctionValueWatcher";

    public static final long RECONNECT_BASE_MS = 1000L;
    public static final long RECONNECT_MAX_MS = 30000L;

    private CarConstants() {
    }
}
