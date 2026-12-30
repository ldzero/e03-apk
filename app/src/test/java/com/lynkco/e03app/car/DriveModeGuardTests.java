package com.lynkco.e03app.car;

/** S2-1 驾驶模式记忆 L2 测试（纯 JVM）。 */
public final class DriveModeGuardTests {
    private DriveModeGuardTests() {
    }

    public static void run() throws Exception {
        testDisabledNoWrite();
        testInvalidTargetNoWrite();
        testSameModeNoWrite();
        testNotParkedRejected();
        testApplySuccess();
        testReadbackMismatchSuspends();
        testWriteCooldown();
        testExternalModeFollowsTarget();
        testManualApplyWorksWhenMemoryDisabled();
        System.out.println("DriveModeGuardTests: 9 cases passed");
    }

    private static void testDisabledNoWrite() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_ECO);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 0f);
        FakeSettings settings = new FakeSettings(false, CarConstants.MODE_SPORT);
        DriveModeGuard guard = new DriveModeGuard(gateway, new TestClock(1000L), settings, 0L);

        guard.evaluate("boot");

        check(gateway.writeCount == 0, "记忆关闭时不得写入");
        check(guard.getState() == DriveModeGuard.STATE_DISABLED, "记忆关闭应为 DISABLED");
    }

    private static void testInvalidTargetNoWrite() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_ECO);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 0f);
        FakeSettings settings = new FakeSettings(true, 123);
        DriveModeGuard guard = new DriveModeGuard(gateway, new TestClock(1000L), settings, 0L);

        guard.evaluate("boot");

        check(gateway.writeCount == 0, "目标模式非法时不得写入");
        check(guard.getState() == DriveModeGuard.STATE_IDLE, "应回到 IDLE");
    }

    private static void testSameModeNoWrite() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_COMFORT);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 0f);
        FakeSettings settings = new FakeSettings(true, CarConstants.MODE_COMFORT);
        DriveModeGuard guard = new DriveModeGuard(gateway, new TestClock(1000L), settings, 0L);

        guard.evaluate("boot");

        check(gateway.writeCount == 0, "当前即目标模式时不得写入");
        check(guard.getState() == DriveModeGuard.STATE_IDLE, "应回到 IDLE");
    }

    private static void testNotParkedRejected() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_ECO);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 12f);
        FakeSettings settings = new FakeSettings(true, CarConstants.MODE_SPORT);
        DriveModeGuard guard = new DriveModeGuard(gateway, new TestClock(1000L), settings, 0L);

        guard.evaluate("boot");
        check(gateway.writeCount == 0, "行车中不得写入模式");

        gateway.sensors.remove(CarConstants.SENSOR_CAR_SPEED);
        guard.evaluate("reconnect");
        check(gateway.writeCount == 0, "车速不可读时不得写入模式");
        check(guard.getState() == DriveModeGuard.STATE_IDLE, "放弃后应回到 IDLE");

        check(!guard.requestApply(CarConstants.MODE_SPORT), "行车中手动切换应被拒绝");
        check(gateway.writeCount == 0, "被拒绝时不得产生写入");
    }

    private static void testApplySuccess() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_ECO);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 0f);
        FakeSettings settings = new FakeSettings(true, CarConstants.MODE_SPORT);
        TestClock clock = new TestClock(1000L);
        DriveModeGuard guard = new DriveModeGuard(gateway, clock, settings, 0L);

        guard.evaluate("boot");

        check(gateway.writeCount == 1, "应写入一次");
        check(gateway.readFunction(CarConstants.FUNC_DRIVE_MODE).intValue()
                == CarConstants.MODE_SPORT, "回读应为运动模式");
        check(guard.getState() == DriveModeGuard.STATE_IDLE, "成功后应为 IDLE");
        check(guard.getLastWriteAtMs() == 1000L, "应记录写入时间");
        check(settings.target == CarConstants.MODE_SPORT, "目标模式应保持运动");
    }

    private static void testReadbackMismatchSuspends() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.writeTakesEffect = false;
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_ECO);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 0f);
        FakeSettings settings = new FakeSettings(true, CarConstants.MODE_SPORT);
        DriveModeGuard guard = new DriveModeGuard(gateway, new TestClock(1000L), settings, 0L);

        guard.evaluate("boot");

        check(gateway.writeCount == 2, "回读不一致应重试一次（共 2 次写入）");
        check(guard.getState() == DriveModeGuard.STATE_SUSPENDED, "连续失败应暂停");
        check(settings.target == CarConstants.MODE_SPORT, "失败不得改动目标模式");
    }

    private static void testWriteCooldown() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_ECO);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 0f);
        FakeSettings settings = new FakeSettings(true, CarConstants.MODE_SPORT);
        TestClock clock = new TestClock(1000L);
        DriveModeGuard guard = new DriveModeGuard(gateway, clock, settings, 0L);

        guard.evaluate("boot");
        check(gateway.writeCount == 1, "首次应写入");

        settings.target = CarConstants.MODE_ECO;
        clock.now = 2000L;
        guard.evaluate("recover");
        check(gateway.writeCount == 1, "3 秒冷却内不得再次写入");

        clock.now = 5000L;
        guard.evaluate("recover");
        check(gateway.writeCount == 2, "冷却结束后应允许写入");
        check(gateway.readFunction(CarConstants.FUNC_DRIVE_MODE).intValue()
                == CarConstants.MODE_ECO, "应写回经济模式");
    }

    private static void testExternalModeFollowsTarget() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_ECO);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 0f);
        FakeSettings settings = new FakeSettings(true, CarConstants.MODE_SPORT);
        TestClock clock = new TestClock(1000L);
        DriveModeGuard guard = new DriveModeGuard(gateway, clock, settings, 0L);

        guard.evaluate("boot");
        check(settings.target == CarConstants.MODE_SPORT, "写入成功后目标应为运动");

        clock.now = 2500L;
        guard.noteExternalModeChange(CarConstants.MODE_ECO);
        check(settings.target == CarConstants.MODE_SPORT, "写入后 2 秒内应忽略回声");

        clock.now = 5000L;
        guard.noteExternalModeChange(CarConstants.MODE_ECO);
        check(settings.target == CarConstants.MODE_ECO, "窗口外应跟随手动切换");
        check(gateway.writeCount == 1, "跟随手动切换不得写回");
    }

    private static void testManualApplyWorksWhenMemoryDisabled() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_ECO);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 0f);
        FakeSettings settings = new FakeSettings(false, CarConstants.MODE_ECO);
        DriveModeGuard guard = new DriveModeGuard(gateway, new TestClock(1000L), settings, 0L);

        check(guard.requestApply(CarConstants.MODE_COMFORT), "记忆关闭时手动切换仍应生效");
        check(gateway.readFunction(CarConstants.FUNC_DRIVE_MODE).intValue()
                == CarConstants.MODE_COMFORT, "应切到舒适模式");
        check(settings.target == CarConstants.MODE_ECO, "记忆关闭时不应改动目标模式");
        check(!guard.requestApply(999), "非法模式应被拒绝");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class FakeSettings implements DriveModeSettings {
        boolean enabled;
        int target;

        FakeSettings(boolean enabled, int target) {
            this.enabled = enabled;
            this.target = target;
        }

        @Override
        public boolean isMemoryEnabled() {
            return enabled;
        }

        @Override
        public void setMemoryEnabled(boolean value) {
            enabled = value;
        }

        @Override
        public int getTargetMode() {
            return target;
        }

        @Override
        public void setTargetMode(int mode) {
            target = mode;
        }
    }
}
