package com.lynkco.e03app.car;

import com.lynkco.e03app.data.UnitConverter;
import com.lynkco.e03app.util.Clock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** S1-3/S2-9 油量/容量/续航 L2 测试（纯 JVM）。 */
public final class FuelReaderTests {
    private FuelReaderTests() {
    }

    public static void run() throws Exception {
        testUnitConverter();
        testFuelAndCapacityDefaultOverride();
        testCalibrationOverrideToggle();
        testRangeZeroAndFallbackCapacity();
        testFailureKeepsLastValid();
        System.out.println("FuelReaderTests: 5 cases passed");
    }

    private static void testUnitConverter() {
        check(Math.abs(UnitConverter.mLToL(22000f) - 22f) < 0.001f, "22000mL 应为 22L");
        check(Float.isNaN(UnitConverter.mLToL(-1f)), "负油量应为 NaN");
        check(Math.abs(UnitConverter.resolveTankCapacityL(55000f, 50f, true) - 50f) < 0.001f,
                "覆盖开时标定值 50L 应优先于 ICarInfo 55L");
        check(Math.abs(UnitConverter.resolveTankCapacityL(55000f, 60f, true) - 60f) < 0.001f,
                "覆盖开时标定值 60L 应优先");
        check(Math.abs(UnitConverter.resolveTankCapacityL(55000f, 50f, false) - 55f) < 0.001f,
                "覆盖关时 ICarInfo 55000mL 应为 55L");
        check(Math.abs(UnitConverter.resolveTankCapacityL(null, 50f, false) - 50f) < 0.001f,
                "ICarInfo 不可用应回退标定值");
        check(Math.abs(UnitConverter.resolveTankCapacityL(null, 0f, true) - 50f) < 0.001f,
                "标定非法应兜底 50L");
        check(Math.abs(UnitConverter.computeFuelPercent(22f, 50f) - 44f) < 0.001f,
                "22/50 应为 44%");
        check(UnitConverter.normalizeRangeKm(431f, 22f) == 431, "431km 应保留");
        check(UnitConverter.normalizeRangeKm(0f, 22f) == -1, "油量>5L 且续航0应为不可用");
        check(UnitConverter.normalizeRangeKm(0f, 2f) == 0, "低油量续航0可显示0");
        check(UnitConverter.normalizeRangeKm(-5f, 22f) == -1, "负续航应为不可用");
    }

    private static void testFuelAndCapacityDefaultOverride() {
        MutableClock clock = new MutableClock(1000L);
        FakeGateway gateway = new FakeGateway();
        gateway.sensors.put(CarConstants.SENSOR_FUEL_LEVEL, 22000f);
        gateway.sensors.put(CarConstants.SENSOR_ENDURANCE, 431f);
        gateway.sensors.put(CarConstants.SENSOR_ODOMETER, 25976f);
        gateway.carInfo.put(CarConstants.INFO_FUEL_CAPACITY, 55000f);
        FuelReader reader = new FuelReader(gateway, clock);
        FuelReader.Reading r = reader.refresh();
        check(Math.abs(r.fuelL - 22f) < 0.001f, "油量应为 22.0L");
        check(Math.abs(r.tankCapacityL - 50f) < 0.001f, "默认标定 50L 应覆盖 ICarInfo 55L");
        check(Math.abs(r.fuelPercent - 44f) < 0.001f, "油量百分比应为 44%");
        check(r.rangeKm == 431, "续航应为 431km");
        check(Math.abs(r.odometerKm - 25976f) < 0.001f, "总里程应为 25976");
        check(r.updatedAtMs == 1000L && r.fuelUpdatedAtMs == 1000L, "时间戳应使用注入时钟");
        check(r.error == null, "正常读取不应有错误");
    }

    private static void testCalibrationOverrideToggle() {
        MutableClock clock = new MutableClock(1500L);
        FakeGateway gateway = new FakeGateway();
        gateway.sensors.put(CarConstants.SENSOR_FUEL_LEVEL, 22000f);
        gateway.carInfo.put(CarConstants.INFO_FUEL_CAPACITY, 55000f);
        FuelReader reader = new FuelReader(gateway, clock, 50f, true);
        FuelReader.Reading r = reader.refresh();
        check(Math.abs(r.tankCapacityL - 50f) < 0.001f, "覆盖开：应为 50L");

        reader.setTankConfig(50f, false);
        r = reader.refresh();
        check(Math.abs(r.tankCapacityL - 55f) < 0.001f, "关闭覆盖：应回退 ICarInfo 55L");
        check(Math.abs(r.fuelPercent - 40f) < 0.001f, "关闭覆盖：22/55 应为 40%");

        reader.setTankConfig(45f, true);
        r = reader.refresh();
        check(Math.abs(r.tankCapacityL - 45f) < 0.001f, "修改标定为 45L 应生效");
        check(Math.abs(r.fuelPercent - 48.89f) < 0.05f, "22/45 应约 48.9%");

        gateway.carInfo.remove(CarConstants.INFO_FUEL_CAPACITY);
        reader.setTankConfig(45f, false);
        r = reader.refresh();
        check(Math.abs(r.tankCapacityL - 45f) < 0.001f, "关闭覆盖且 ICarInfo 缺失应回退标定值");
    }

    private static void testRangeZeroAndFallbackCapacity() {
        MutableClock clock = new MutableClock(2000L);
        FakeGateway gateway = new FakeGateway();
        gateway.sensors.put(CarConstants.SENSOR_FUEL_LEVEL, 22000f);
        gateway.sensors.put(CarConstants.SENSOR_ENDURANCE, 0f);
        FuelReader reader = new FuelReader(gateway, clock, 60f, false);
        FuelReader.Reading r = reader.refresh();
        check(r.rangeKm == -1, "油量>5L 时续航 0 应为不可用 -1");
        check(Math.abs(r.tankCapacityL - 60f) < 0.001f, "关闭覆盖且容量缺失应使用标定 60L");
        check(Math.abs(r.fuelPercent - 36.666f) < 0.1f, "22/60 应约 36.7%");

        gateway.sensors.put(CarConstants.SENSOR_FUEL_LEVEL, 2000f);
        r = reader.refresh();
        check(r.rangeKm == 0, "低油量时续航 0 可显示为 0");
        check(Math.abs(r.fuelL - 2f) < 0.001f, "油量应为 2L");
    }

    private static void testFailureKeepsLastValid() {
        MutableClock clock = new MutableClock(3000L);
        FakeGateway gateway = new FakeGateway();
        gateway.sensors.put(CarConstants.SENSOR_FUEL_LEVEL, 22000f);
        gateway.sensors.put(CarConstants.SENSOR_ENDURANCE, 431f);
        gateway.sensors.put(CarConstants.SENSOR_ODOMETER, 25976f);
        gateway.carInfo.put(CarConstants.INFO_FUEL_CAPACITY, 55000f);
        FuelReader reader = new FuelReader(gateway, clock);
        reader.refresh();

        clock.now = 4000L;
        gateway.sensors.remove(CarConstants.SENSOR_FUEL_LEVEL);
        gateway.sensors.remove(CarConstants.SENSOR_ENDURANCE);
        gateway.sensors.remove(CarConstants.SENSOR_ODOMETER);
        FuelReader.Reading r = reader.refresh();
        check(Math.abs(r.fuelL - 22f) < 0.001f, "读取失败应保留上次油量");
        check(r.rangeKm == 431, "读取失败应保留上次续航");
        check(r.fuelUpdatedAtMs == 3000L, "读取失败应保留上次油量时间戳");
        check(r.odometerUpdatedAtMs == 3000L, "读取失败应保留上次里程时间戳");
        check("读取失败".equals(r.error), "应标记读取失败");

        gateway.connected = false;
        r = reader.refresh();
        check("未连接".equals(r.error), "断连应标记未连接");
        check(Math.abs(r.fuelL - 22f) < 0.001f, "断连应保留上次有效油量");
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
        final Map<Integer, Float> sensors = new HashMap<Integer, Float>();
        final Map<Integer, Float> carInfo = new HashMap<Integer, Float>();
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
            return null;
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
            return carInfo.get(infoId);
        }

        @Override
        public void registerFunctionWatcher(FunctionWatcher watcher) {
            watchers.add(watcher);
        }

        @Override
        public void unregisterFunctionWatcher(FunctionWatcher watcher) {
            watchers.remove(watcher);
        }
    }
}
