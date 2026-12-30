package com.lynkco.e03app.car;

/** S2-6 行车锁定判定与遮罩文案 L2 测试（纯 JVM，I-015 方案 A）。 */
public final class DriveLockPolicyTests {
    private DriveLockPolicyTests() {
    }

    public static void run() {
        testParkedBoundaries();
        testDrivingLocked();
        testUnknownSpeedLocked();
        testConsistencyWithIsParked();
        testCopyHasNoGearWord();
        System.out.println("DriveLockPolicyTests: 65 assertions passed");
    }

    private static void testParkedBoundaries() {
        Float[] speeds = {0f, 0.5f, 0.9f, 0.999f};
        for (Float speed : speeds) {
            DriveLockPolicy.State state = DriveLockPolicy.resolve(speed);
            check(state == DriveLockPolicy.State.UNLOCKED, "驻车不锁 speed=" + speed);
            check(!state.locked, "locked=false speed=" + speed);
            check("".equals(state.title), "驻车无标题 speed=" + speed);
            check("".equals(state.subtitle), "驻车无副标题 speed=" + speed);
        }
    }

    private static void testDrivingLocked() {
        Float[] speeds = {1f, 1.5f, 12f};
        for (Float speed : speeds) {
            DriveLockPolicy.State state = DriveLockPolicy.resolve(speed);
            check(state == DriveLockPolicy.State.LOCKED_DRIVING, "行驶锁定 speed=" + speed);
            check(state.locked, "locked=true speed=" + speed);
            check("行驶中不可操作".equals(state.title), "行驶标题 speed=" + speed);
            check("停车后即可操作".equals(state.subtitle), "行驶副标题 speed=" + speed);
        }
    }

    private static void testUnknownSpeedLocked() {
        Float[] speeds = {null, Float.NaN, -1f, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY};
        for (Float speed : speeds) {
            DriveLockPolicy.State state = DriveLockPolicy.resolve(speed);
            check(state == DriveLockPolicy.State.LOCKED_SPEED_UNKNOWN,
                    "不可读锁定 speed=" + speed);
            check(state.locked, "locked=true speed=" + speed);
            check("无法确认驻车状态".equals(state.title), "不可读标题 speed=" + speed);
            check("停车后即可操作".equals(state.subtitle), "不可读副标题 speed=" + speed);
        }
    }

    private static void testConsistencyWithIsParked() {
        Float[] speeds = {null, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY,
                -1f, 0f, 0.5f, 0.999f, 1f, 1.5f, 12f};
        for (Float speed : speeds) {
            check(DriveLockPolicy.isLocked(speed) == !DriveModeGuard.isParked(speed),
                    "锁定与 isParked 同源 speed=" + speed);
        }
    }

    private static void testCopyHasNoGearWord() {
        for (DriveLockPolicy.State state : DriveLockPolicy.State.values()) {
            check(state.title.indexOf("挡") < 0, "标题不出现挡位 state=" + state);
            check(state.title.indexOf("P") < 0 && state.subtitle.indexOf("P") < 0,
                    "文案不出现 P 挡 state=" + state);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
