package com.lynkco.e03app.car;

/**
 * S2-6 行车锁定判定与遮罩文案纯逻辑（I-015 方案 A，SDD 5.1.3）：
 * 锁定 = 非驻车 = 车速 >=1 km/h 或不可读（null/NaN/Infinite/负值），
 * 与 {@link DriveModeGuard#isParked(Float)} 同源；只做状态判定，不依赖 Android/UI。
 */
public final class DriveLockPolicy {
    public enum State {
        UNLOCKED(false, "", ""),
        LOCKED_DRIVING(true, "行驶中不可操作", "停车后即可操作"),
        LOCKED_SPEED_UNKNOWN(true, "无法确认驻车状态", "停车后即可操作");

        public final boolean locked;
        public final String title;
        public final String subtitle;

        State(boolean locked, String title, String subtitle) {
            this.locked = locked;
            this.title = title;
            this.subtitle = subtitle;
        }
    }

    private DriveLockPolicy() {
    }

    /**
     * 驻车（0 <= 车速 < 1）不锁；车速 >=1 为行驶锁定；null/NaN/Infinite/负值视为不可读锁定。
     */
    public static State resolve(Float speedKph) {
        if (DriveModeGuard.isParked(speedKph)) {
            return State.UNLOCKED;
        }
        if (speedKph == null) {
            return State.LOCKED_SPEED_UNKNOWN;
        }
        float value = speedKph.floatValue();
        if (Float.isNaN(value) || Float.isInfinite(value) || value < 0f) {
            return State.LOCKED_SPEED_UNKNOWN;
        }
        return State.LOCKED_DRIVING;
    }

    /** 模式写入/设置控件/配对入口统一锁定判定。 */
    public static boolean isLocked(Float speedKph) {
        return resolve(speedKph).locked;
    }
}
