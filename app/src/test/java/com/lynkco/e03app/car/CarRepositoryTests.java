package com.lynkco.e03app.car;

import com.lynkco.e03app.data.VehicleSnapshot;
import com.lynkco.e03app.util.Clock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** S1-2 车况聚合 L2 测试（纯 JVM）。 */
public final class CarRepositoryTests {
    private CarRepositoryTests() {
    }

    public static void run() throws Exception {
        testPollAndValidation();
        testSpeedKmhNoConversion();
        testModeCallbackDelayedVerify();
        testDisconnectKeepsLastValues();
        System.out.println("CarRepositoryTests: 4 cases passed");
    }

    /** 车速口径回归（ADR-0009）：1048832 原始值即 km/h，直接使用，禁止乘 3.6。 */
    private static void testSpeedKmhNoConversion() throws Exception {
        MutableClock clock = new MutableClock(1000L);
        FakeGateway gateway = new FakeGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_ECO);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 40f);
        CarRepository repo = new CarRepository(gateway, clock, 3600000L, 40L);
        repo.start();
        Thread.sleep(80L);
        repo.refreshOnce();
        VehicleSnapshot s = repo.getSnapshot();
        check(Math.abs(s.speedKph - 40f) < 0.001f, "raw 40 km/h 应原样保留，不得乘 3.6");
        check(s.speedKph < 125f, "raw 40 不得被误判为无效");
        repo.stop();
    }

    private static void testPollAndValidation() throws Exception {
        MutableClock clock = new MutableClock(1000L);
        FakeGateway gateway = new FakeGateway();
        CarRepository repo = new CarRepository(gateway, clock, 3600000L, 40L);
        repo.start();
        Thread.sleep(80L);

        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_COMFORT);
        gateway.functions.put(CarConstants.FUNC_ENGINE_STOP_START, CarConstants.ISS_OFF);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 30.5f);
        gateway.sensors.put(CarConstants.SENSOR_ODOMETER, 25976f);
        clock.now = 5000L;
        repo.refreshOnce();
        VehicleSnapshot s = repo.getSnapshot();
        check(s.carConnected, "应已连接");
        check(s.driveMode == CarConstants.MODE_COMFORT, "应解析为舒适模式");
        check(s.iss == CarConstants.ISS_OFF, "ISS 应为 0");
        check(Math.abs(s.speedKph - 30.5f) < 0.001f, "车速应保留 30.5");
        check(Math.abs(s.odometerKm - 25976f) < 0.001f, "总里程应保留 25976");
        check(s.updatedAtMs == 5000L, "更新时间应为注入时钟");

        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, 123);
        gateway.functions.put(CarConstants.FUNC_ENGINE_STOP_START, 7);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, -3f);
        gateway.sensors.remove(CarConstants.SENSOR_ODOMETER);
        clock.now = 6000L;
        repo.refreshOnce();
        s = repo.getSnapshot();
        check(s.driveMode == CarConstants.MODE_UNKNOWN, "非法模式应置未知");
        check(s.iss == CarConstants.ISS_UNKNOWN, "非法 ISS 应置未知");
        check(Float.isNaN(s.speedKph), "负车速应置未知 NaN");
        check(Math.abs(s.odometerKm - 25976f) < 0.001f, "读取失败应保留旧总里程");
        repo.stop();
    }

    private static void testModeCallbackDelayedVerify() throws Exception {
        MutableClock clock = new MutableClock(1000L);
        FakeGateway gateway = new FakeGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_ECO);
        gateway.functions.put(CarConstants.FUNC_ENGINE_STOP_START, CarConstants.ISS_ON);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 0f);
        gateway.sensors.put(CarConstants.SENSOR_ODOMETER, 100f);
        CarRepository repo = new CarRepository(gateway, clock, 3600000L, 40L);
        repo.start();
        Thread.sleep(80L);
        repo.refreshOnce();
        check(repo.getSnapshot().driveMode == CarConstants.MODE_ECO, "初始应为经济模式");

        clock.now = 7000L;
        gateway.fire(CarConstants.FUNC_DRIVE_MODE, 0, CarConstants.MODE_SPORT);
        Thread.sleep(180L);
        VehicleSnapshot s = repo.getSnapshot();
        check(s.driveMode == CarConstants.MODE_ECO, "延时复核应以读取值为准");
        check(s.updatedAtMs == 7000L, "模式复核应更新时间");
        repo.stop();
    }

    private static void testDisconnectKeepsLastValues() throws Exception {
        MutableClock clock = new MutableClock(1000L);
        FakeGateway gateway = new FakeGateway();
        gateway.functions.put(CarConstants.FUNC_DRIVE_MODE, CarConstants.MODE_SPORT);
        gateway.sensors.put(CarConstants.SENSOR_CAR_SPEED, 12f);
        CarRepository repo = new CarRepository(gateway, clock, 3600000L, 40L);
        repo.start();
        Thread.sleep(80L);
        repo.refreshOnce();
        gateway.connected = false;
        clock.now = 9000L;
        repo.refreshOnce();
        VehicleSnapshot s = repo.getSnapshot();
        check(!s.carConnected, "应标记未连接");
        check("未连接".equals(s.error), "错误应为未连接");
        check(s.driveMode == CarConstants.MODE_SPORT, "断连应保留上次有效模式");
        check(Math.abs(s.speedKph - 12f) < 0.001f, "断连应保留上次有效车速");
        repo.stop();
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class MutableClock implements Clock {
        long now;

        MutableClock(long now) {
            this.now = now;
        }

        @Override
        public long now() {
            return now;
        }
    }

    private static final class FakeGateway implements CarGateway {
        boolean connected = true;
        final Map<Integer, Integer> functions = new HashMap<Integer, Integer>();
        final Map<Integer, Float> sensors = new HashMap<Integer, Float>();
        final List<FunctionWatcher> watchers = new ArrayList<FunctionWatcher>();

        @Override
        public void connect() {
            connected = true;
        }

        @Override
        public void disconnect() {
            connected = false;
        }

        @Override
        public boolean isConnected() {
            return connected;
        }

        @Override
        public Integer readFunction(int func) {
            return functions.get(func);
        }

        @Override
        public boolean writeFunction(int func, int value) {
            return false;
        }

        @Override
        public Float readSensor(int sensorType) {
            return sensors.get(sensorType);
        }

        @Override
        public Float readCarInfo(int infoId) {
            return null;
        }

        @Override
        public void registerFunctionWatcher(FunctionWatcher watcher) {
            watchers.add(watcher);
        }

        @Override
        public void unregisterFunctionWatcher(FunctionWatcher watcher) {
            watchers.remove(watcher);
        }

        void fire(int func, int zone, int value) {
            for (FunctionWatcher watcher : watchers) {
                watcher.onFunctionChanged(func, zone, value);
            }
        }
    }
}
