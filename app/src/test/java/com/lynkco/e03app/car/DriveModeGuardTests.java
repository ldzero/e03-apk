package com.lynkco.e03app.car;

/** S2-1/S2-9 驾驶模式恢复 L2 测试（纯 JVM）。 */
public final class DriveModeGuardTests {
    private static final long WINDOW_MS = 15000L;

    private DriveModeGuardTests() {
    }

    public static void run() throws Exception {
        testRestoreDisabledNoWrite();
        testSameModeNoWrite();
        testNotParkedRetriesWithinWindow();
        testStartupWindowExpires();
        testApplySuccess();
        testReadbackMismatchSuspends();
        testWriteCooldown();
        testExternalModeFollowsLast();
        testStartupWindowIgnoresDefaultObservation();
        testManualApplyUpdatesLastWhenRestoreDisabled();
        System.out.println("DriveModeGuardTests: 10 cases passed");
    }

    private static DriveModeGuard newGuard(FakeCarGateway gateway, TestClock clock,
                                           FakeSettings settings) {
        return new DriveModeGuard(gateway, clock, settings, 0L, WINDOW_MS);
    }

    private static void testRestoreDisabledNoWrite() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_ECO);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 0f);
        FakeSettings settings = new FakeSettings(false, CarConstants.MODE_SPORT);
        DriveModeGuard guard = newGuard(gateway, new TestClock(1000L), settings);

        guard.onStartup();
        guard.evaluate("startup_retry");

        check(gateway.writeCount == 0, "恢复关闭时不得写入");
        check(!guard.isStartupPending(), "恢复关闭不应处于待恢复");
        check(guard.getState() == DriveModeGuard.STATE_DISABLED, "恢复关闭应为 DISABLED");
    }

    private static void testSameModeNoWrite() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_COMFORT);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 0f);
        FakeSettings settings = new FakeSettings(true, CarConstants.MODE_COMFORT);
        DriveModeGuard guard = newGuard(gateway, new TestClock(1000L), settings);

        guard.onStartup();

        check(gateway.writeCount == 0, "当前即上次模式时不得写入");
        check(!guard.isStartupPending(), "同值应结束恢复流程");
        check(guard.getState() == DriveModeGuard.STATE_IDLE, "应回到 IDLE");
    }

    private static void testNotParkedRetriesWithinWindow() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_ECO);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 12f);
        FakeSettings settings = new FakeSettings(true, CarConstants.MODE_SPORT);
        TestClock clock = new TestClock(1000L);
        DriveModeGuard guard = newGuard(gateway, clock, settings);

        guard.onStartup();
        check(gateway.writeCount == 0, "行车中不得写入模式");
        check(guard.isStartupPending(), "非驻车应保留待恢复状态");
        check(guard.getState() == DriveModeGuard.STATE_IDLE, "暂缓后应回到 IDLE");

        clock.now = 2000L;
        guard.evaluate("startup_retry");
        check(gateway.writeCount == 0, "窗口内仍非驻车不得写入");
        check(guard.isStartupPending(), "窗口未结束应继续重试");

        gateway.sensors.remove(CarConstants.SENSOR_CAR_SPEED);
        clock.now = 3000L;
        guard.evaluate("startup_retry");
        check(gateway.writeCount == 0, "车速不可读时不得写入");
        check(guard.isStartupPending(), "车速不可读应保留待恢复");

        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 0f);
        clock.now = 4000L;
        guard.evaluate("startup_retry");
        check(gateway.writeCount == 1, "驻车且信号就绪后应完成写回");
        check(guard.readMode() == CarConstants.MODE_SPORT, "应恢复为上次运动模式");
        check(!guard.isStartupPending(), "成功后应结束待恢复");
    }

    private static void testStartupWindowExpires() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_ECO);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 12f);
        FakeSettings settings = new FakeSettings(true, CarConstants.MODE_SPORT);
        TestClock clock = new TestClock(1000L);
        DriveModeGuard guard = newGuard(gateway, clock, settings);

        guard.onStartup();
        clock.now = 1000L + WINDOW_MS + 1L;
        guard.evaluate("startup_retry");
        check(!guard.isStartupPending(), "窗口结束应放弃恢复");
        check(gateway.writeCount == 0, "窗口结束不得写入");

        clock.now = 20000L;
        guard.evaluate("startup_retry");
        check(gateway.writeCount == 0, "窗口外不得再写入");

        guard.onStartupWindowEnd();
        check(!guard.isStartupPending(), "onStartupWindowEnd 应清除 pending");
        check(guard.getState() == DriveModeGuard.STATE_IDLE, "窗口结束应回到 IDLE");
    }

    private static void testApplySuccess() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_ECO);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 0f);
        FakeSettings settings = new FakeSettings(true, CarConstants.MODE_SPORT);
        TestClock clock = new TestClock(1000L);
        DriveModeGuard guard = newGuard(gateway, clock, settings);

        guard.onStartup();

        check(gateway.writeCount == 1, "应写入一次");
        check(gateway.readFunction(CarConstants.FUNC_DRIVE_MODE).intValue()
                == CarConstants.MODE_SPORT, "回读应为运动模式");
        check(guard.getState() == DriveModeGuard.STATE_IDLE, "成功后应为 IDLE");
        check(guard.getLastWriteAtMs() == 1000L, "应记录写入时间");
        check(!guard.isStartupPending(), "成功后应结束恢复");
        check(settings.last == CarConstants.MODE_SPORT, "上次模式应保持运动");
    }

    private static void testReadbackMismatchSuspends() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.writeTakesEffect = false;
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_ECO);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 0f);
        FakeSettings settings = new FakeSettings(true, CarConstants.MODE_SPORT);
        DriveModeGuard guard = newGuard(gateway, new TestClock(1000L), settings);

        guard.onStartup();

        check(gateway.writeCount == 2, "回读不一致应重试一次（共 2 次写入）");
        check(guard.getState() == DriveModeGuard.STATE_SUSPENDED, "连续失败应暂停");
        check(!guard.isStartupPending(), "失败后停止本轮恢复");
        check(settings.last == CarConstants.MODE_SPORT, "失败不得改动上次模式");
    }

    private static void testWriteCooldown() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_ECO);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 0f);
        FakeSettings settings = new FakeSettings(true, CarConstants.MODE_SPORT);
        TestClock clock = new TestClock(1000L);
        DriveModeGuard guard = newGuard(gateway, clock, settings);

        guard.onStartup();
        check(gateway.writeCount == 1, "首次应写入");

        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_ECO);
        clock.now = 2000L;
        check(!guard.requestApply(CarConstants.MODE_SPORT), "3 秒冷却内手动切换应拒绝");
        check(gateway.writeCount == 1, "冷却内不得再次写入");

        clock.now = 5000L;
        check(guard.requestApply(CarConstants.MODE_SPORT), "冷却结束后手动切换应允许");
        check(gateway.writeCount == 2, "应产生第二次写入");
        check(guard.readMode() == CarConstants.MODE_SPORT, "应写回运动模式");
    }

    private static void testExternalModeFollowsLast() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_SPORT);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 0f);
        FakeSettings settings = new FakeSettings(true, CarConstants.MODE_SPORT);
        TestClock clock = new TestClock(1000L);
        DriveModeGuard guard = newGuard(gateway, clock, settings);

        guard.onStartup();
        check(gateway.writeCount == 0, "同值启动不应写入");

        clock.now = 3000L;
        guard.onModeObserved(CarConstants.MODE_ECO);
        check(settings.last == CarConstants.MODE_ECO, "窗口外应跟随手动切换更新上次模式");
        check(gateway.writeCount == 0, "跟随手动切换不得写回");
    }

    private static void testStartupWindowIgnoresDefaultObservation() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_SPORT);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 12f);
        FakeSettings settings = new FakeSettings(true, CarConstants.MODE_SPORT);
        TestClock clock = new TestClock(1000L);
        DriveModeGuard guard = newGuard(gateway, clock, settings);

        guard.onStartup();
        check(guard.isStartupPending(), "非驻车应保留待恢复");
        guard.onModeObserved(CarConstants.MODE_COMFORT);
        check(settings.last == CarConstants.MODE_SPORT, "启动保护窗口内不得覆盖上次模式");

        guard.onStartupWindowEnd();
        guard.onModeObserved(CarConstants.MODE_COMFORT);
        check(settings.last == CarConstants.MODE_COMFORT, "窗口结束后应跟随模式变化");
    }

    private static void testManualApplyUpdatesLastWhenRestoreDisabled() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_ECO);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 0f);
        FakeSettings settings = new FakeSettings(false, CarConstants.MODE_ECO);
        DriveModeGuard guard = newGuard(gateway, new TestClock(1000L), settings);

        check(guard.requestApply(CarConstants.MODE_COMFORT), "恢复关闭时手动切换仍应生效");
        check(guard.readMode() == CarConstants.MODE_COMFORT, "应切到舒适模式");
        check(settings.last == CarConstants.MODE_COMFORT, "手动切换成功应更新上次模式");
        check(!guard.requestApply(999), "非法模式应被拒绝");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class FakeSettings implements DriveModeSettings {
        boolean enabled;
        int last;

        FakeSettings(boolean enabled, int last) {
            this.enabled = enabled;
            this.last = last;
        }

        @Override
        public boolean isRestoreEnabled() {
            return enabled;
        }

        @Override
        public void setRestoreEnabled(boolean value) {
            enabled = value;
        }

        @Override
        public int getLastMode() {
            return last;
        }

        @Override
        public void setLastMode(int mode) {
            last = mode;
        }
    }
}
