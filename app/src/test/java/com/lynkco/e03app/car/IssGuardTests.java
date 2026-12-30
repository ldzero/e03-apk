package com.lynkco.e03app.car;

/** S2-2 启停守护 L2 测试（纯 JVM）。 */
public final class IssGuardTests {
    private IssGuardTests() {
    }

    public static void run() throws Exception {
        testDisabledNoWrite();
        testInterveneInWindow();
        testOutsideWindowIgnored();
        testCooldownSkips();
        testMaxWritesPerRound();
        testTwoFailuresSuspend();
        testReadbackNotOneSkips();
        System.out.println("IssGuardTests: 7 cases passed");
    }

    private static void testDisabledNoWrite() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_ENGINE_STOP_START, CarConstants.ISS_ON);
        IssGuardStateMachine guard = new IssGuardStateMachine(gateway, new TestClock(1000L), 0L);
        guard.setEnabled(false);

        guard.onDriveModeChanged(CarConstants.MODE_SPORT);
        guard.onIssChanged(CarConstants.ISS_ON);

        check(gateway.writeCount == 0, "守护关闭时不得写入 ISS");
        check(guard.getState() == IssGuardStateMachine.STATE_DISABLED, "关闭应为 DISABLED");
    }

    private static void testInterveneInWindow() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_ENGINE_STOP_START, CarConstants.ISS_ON);
        TestClock clock = new TestClock(1000L);
        IssGuardStateMachine guard = new IssGuardStateMachine(gateway, clock, 0L);
        guard.setEnabled(true);

        guard.onDriveModeChanged(CarConstants.MODE_SPORT);
        clock.now = 2000L;
        guard.onIssChanged(CarConstants.ISS_ON);

        check(gateway.writeCount == 1, "窗口内 ISS=1 应写回一次");
        check(gateway.readFunction(CarConstants.FUNC_ENGINE_STOP_START).intValue()
                == CarConstants.ISS_OFF, "应写回 0");
        check(guard.getWritesThisRound() == 1, "本轮写入计数应为 1");
        check(guard.getState() == IssGuardStateMachine.STATE_COOLDOWN, "成功后应进入冷却");
        check(!guard.isIntervening(), "写回完成后不再处于干预中");
    }

    private static void testOutsideWindowIgnored() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_ENGINE_STOP_START, CarConstants.ISS_ON);
        TestClock clock = new TestClock(1000L);
        IssGuardStateMachine guard = new IssGuardStateMachine(gateway, clock, 0L);
        guard.setEnabled(true);

        guard.onDriveModeChanged(CarConstants.MODE_SPORT);
        clock.now = 9001L;
        guard.onIssChanged(CarConstants.ISS_ON);

        check(gateway.writeCount == 0, "8 秒窗口外不得干预");
        check(guard.getState() == IssGuardStateMachine.STATE_WINDOW_OPEN, "状态应为窗口过期前记录");
    }

    private static void testCooldownSkips() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_ENGINE_STOP_START, CarConstants.ISS_ON);
        TestClock clock = new TestClock(1000L);
        IssGuardStateMachine guard = new IssGuardStateMachine(gateway, clock, 0L);
        guard.setEnabled(true);

        guard.onDriveModeChanged(CarConstants.MODE_SPORT);
        clock.now = 2000L;
        guard.onIssChanged(CarConstants.ISS_ON);
        check(gateway.writeCount == 1, "首次应写回");

        gateway.functions.put(CarConstants.FUNC_ENGINE_STOP_START, CarConstants.ISS_ON);
        clock.now = 3000L;
        guard.onIssChanged(CarConstants.ISS_ON);
        check(gateway.writeCount == 1, "2 秒冷却内不得重复写回");

        clock.now = 4000L;
        guard.onIssChanged(CarConstants.ISS_ON);
        check(gateway.writeCount == 2, "冷却结束后应允许再次写回");
    }

    private static void testMaxWritesPerRound() {
        FakeCarGateway gateway = new FakeCarGateway();
        TestClock clock = new TestClock(1000L);
        IssGuardStateMachine guard = new IssGuardStateMachine(gateway, clock, 0L);
        guard.setEnabled(true);
        guard.onDriveModeChanged(CarConstants.MODE_SPORT);

        for (int i = 0; i < 4; i++) {
            gateway.functions.put(CarConstants.FUNC_ENGINE_STOP_START, CarConstants.ISS_ON);
            clock.now = 1000L + i * 2000L;
            guard.onIssChanged(CarConstants.ISS_ON);
        }

        check(gateway.writeCount == 3, "单轮最多写回 3 次");
        check(guard.getState() == IssGuardStateMachine.STATE_SUSPENDED, "超限后应暂停");
    }

    private static void testTwoFailuresSuspend() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.writeTakesEffect = false;
        gateway.functions.put(CarConstants.FUNC_ENGINE_STOP_START, CarConstants.ISS_ON);
        TestClock clock = new TestClock(1000L);
        IssGuardStateMachine guard = new IssGuardStateMachine(gateway, clock, 0L);
        guard.setEnabled(true);
        guard.onDriveModeChanged(CarConstants.MODE_SPORT);

        clock.now = 2000L;
        guard.onIssChanged(CarConstants.ISS_ON);
        check(gateway.writeCount == 1, "首次失败仍应尝试一次");

        clock.now = 4000L;
        guard.onIssChanged(CarConstants.ISS_ON);
        check(gateway.writeCount == 2, "第二次应再次尝试");
        check(guard.getState() == IssGuardStateMachine.STATE_SUSPENDED, "连续失败 2 次应暂停");
    }

    private static void testReadbackNotOneSkips() {
        FakeCarGateway gateway = new FakeCarGateway();
        gateway.functions.put(CarConstants.FUNC_ENGINE_STOP_START, CarConstants.ISS_OFF);
        IssGuardStateMachine guard = new IssGuardStateMachine(gateway, new TestClock(1000L), 0L);
        guard.setEnabled(true);
        guard.onDriveModeChanged(CarConstants.MODE_SPORT);

        guard.onIssChanged(CarConstants.ISS_ON);

        check(gateway.writeCount == 0, "回读确认 ISS 不为 1 时不得写入");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
