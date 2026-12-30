package com.lynkco.e03app.data;

import com.lynkco.e03app.util.Clock;

/** S3-1 WidgetSnapshot / WidgetStateStore L2 测试（纯 JVM）。 */
public final class WidgetStateStoreTests {
    private WidgetStateStoreTests() {
    }

    public static void run() throws Exception {
        testEmptyStoreLoadsEmpty();
        testUpdateVehiclePersists();
        testUpdateTyresPersistsAndSanitizes();
        testMarkServiceAlive();
        testVehicleAndTyresCoexist();
        testCorruptOrWrongVersionFallsBack();
        testDecodeToleratesInvalidFields();
        testNanSpeedEncodedAsNull();
        testStoreFailureDoesNotCrash();
        System.out.println("WidgetStateStoreTests: 9 cases passed");
    }

    private static void testEmptyStoreLoadsEmpty() {
        WidgetStateStoreImpl store = new WidgetStateStoreImpl(new FakeKeyValueStore(),
                new FixedClock(1000L));
        WidgetSnapshot snapshot = store.load();
        check(snapshot.version == WidgetSnapshot.VERSION, "空快照版本应为 1");
        check(snapshot.updatedAtMs == 0L, "updatedAt 应为 0");
        check(!snapshot.carConnected && !snapshot.serviceAlive, "连接/服务默认 false");
        check(Float.isNaN(snapshot.speedKph), "车速默认 NaN");
        check(snapshot.fuelMl == -1 && snapshot.tankMl == -1, "油量默认 -1");
        check(snapshot.rangeKm == -1, "续航默认 -1");
        check(snapshot.tyres.length == WidgetSnapshot.TYRE_COUNT, "四轮胎位");
        for (int i = 0; i < WidgetSnapshot.TYRE_COUNT; i++) {
            check(snapshot.getTyre(i).pressureKpa == TyreState.PRESSURE_UNKNOWN,
                    "胎压默认无数据: " + i);
            check(snapshot.getTyre(i).temperatureC == TyreState.TEMPERATURE_UNKNOWN,
                    "温度默认无数据: " + i);
        }
    }

    private static void testUpdateVehiclePersists() {
        FakeKeyValueStore raw = new FakeKeyValueStore();
        WidgetStateStoreImpl store = new WidgetStateStoreImpl(raw, new FixedClock(1000L));
        VehicleSnapshot vehicle = new VehicleSnapshot(true, 570491138, 0, 30.5f, 25976f,
                22.0f, 55.0f, 40f, 431, 1767000000000L, null);

        store.updateVehicle(vehicle);

        String json = (String) raw.raw(AppPrefs.KEY_WIDGET_STATE_JSON);
        check(json != null, "应写入 widget_state_json");
        check(json.contains("\"v\":1"), "JSON 含版本");
        check(json.contains("\"updatedAt\":1767000000000"), "JSON 含时间戳");
        check(json.contains("\"fuelMl\":22000"), "L 转 mL 写入");
        check(json.contains("\"tankMl\":55000"), "容量 L 转 mL 写入");
        check(json.contains("\"speedKph\":30.5"), "车速写入");

        WidgetSnapshot snapshot = store.load();
        check(snapshot.carConnected, "车控已连接");
        check(Math.abs(snapshot.speedKph - 30.5f) < 0.001f, "车速回读");
        check(snapshot.fuelMl == 22000 && snapshot.tankMl == 55000, "油量回读");
        check(snapshot.rangeKm == 431, "续航回读");
        check(snapshot.updatedAtMs == 1767000000000L, "时间戳回读");
        check(!snapshot.serviceAlive, "服务状态默认 false");
    }

    private static void testUpdateTyresPersistsAndSanitizes() {
        FakeKeyValueStore raw = new FakeKeyValueStore();
        FixedClock clock = new FixedClock(5000L);
        WidgetStateStoreImpl store = new WidgetStateStoreImpl(raw, clock);
        TyreState normal = new TyreState(0, "AA:BB:CC:DD:EE:01", 240, 32, 92, 0, 0, 1767000000000L);
        TyreState zeroPressure = new TyreState(1, "AA:BB:CC:DD:EE:02", 0, 30, 150, 9, 0, 0L);

        store.updateTyres(new TyreState[] {normal, zeroPressure, null});

        String json = (String) raw.raw(AppPrefs.KEY_WIDGET_STATE_JSON);
        check(json.contains("\"kpa\":240"), "正常胎压写入");
        check(json.contains("\"kpa\":-1"), "0 压应落为无数据 -1");
        check(json.contains("\"b\":-1"), "非法电量应落为 -1");
        check(json.contains("\"alarm\":0"), "非法告警级别应归零");

        WidgetSnapshot snapshot = store.load();
        check(snapshot.updatedAtMs == 5000L, "胎压更新使用时钟时间");
        check("AA:BB:CC:DD:EE:01".equals(snapshot.getTyre(0).mac), "FL MAC");
        check(snapshot.getTyre(0).pressureKpa == 240, "FL 胎压");
        check(snapshot.getTyre(0).temperatureC == 32, "FL 温度");
        check(snapshot.getTyre(0).batteryPct == 92, "FL 电量");
        check(snapshot.getTyre(0).lastSeenAt == 1767000000000L, "FL seen");
        check(snapshot.getTyre(1).pressureKpa == TyreState.PRESSURE_UNKNOWN, "FR 无数据胎压");
        check(snapshot.getTyre(1).batteryPct == TyreState.BATTERY_UNKNOWN, "FR 无数据电量");
        check(snapshot.getTyre(3).pressureKpa == TyreState.PRESSURE_UNKNOWN, "RR 未写入");
    }

    private static void testMarkServiceAlive() {
        FakeKeyValueStore raw = new FakeKeyValueStore();
        WidgetStateStoreImpl store = new WidgetStateStoreImpl(raw, new FixedClock(1000L));
        store.markServiceAlive(true, 2000L);
        check(store.load().serviceAlive, "服务存活应为 true");
        check(store.load().updatedAtMs == 0L, "服务心跳不应刷新数据时间");
        store.markServiceAlive(false, 3000L);
        check(!store.load().serviceAlive, "服务停止应为 false");
    }

    private static void testVehicleAndTyresCoexist() {
        FakeKeyValueStore raw = new FakeKeyValueStore();
        WidgetStateStoreImpl store = new WidgetStateStoreImpl(raw, new FixedClock(1000L));
        store.updateTyres(new TyreState[] {
            new TyreState(2, "AA:BB:CC:DD:EE:03", 232, 31, 76, 0, 0, 99L)
        });
        VehicleSnapshot vehicle = new VehicleSnapshot(true, 570491138, 0, 0f, 100f,
                15.5f, 55.0f, 28f, 280, 4000L, null);
        store.updateVehicle(vehicle);

        WidgetSnapshot snapshot = store.load();
        check(snapshot.fuelMl == 15500, "油量应保留");
        check(snapshot.getTyre(2).pressureKpa == 232, "更新车况不应丢轮胎数据");
        check(snapshot.updatedAtMs == 4000L, "车况更新应刷新时间");
        store.markServiceAlive(true, 5000L);
        check(store.load().getTyre(2).pressureKpa == 232, "心跳不应丢轮胎数据");
        check(store.load().fuelMl == 15500, "心跳不应丢油量");
    }

    private static void testCorruptOrWrongVersionFallsBack() {
        FakeKeyValueStore raw = new FakeKeyValueStore();
        WidgetStateStoreImpl store = new WidgetStateStoreImpl(raw, new FixedClock(1000L));

        raw.putRaw(AppPrefs.KEY_WIDGET_STATE_JSON, "{bad");
        check(store.load().updatedAtMs == 0L, "损坏 JSON 应回退空快照");

        raw.putRaw(AppPrefs.KEY_WIDGET_STATE_JSON, "{\"v\":2,\"updatedAt\":9,\"fuelMl\":1}");
        WidgetSnapshot wrongVersion = store.load();
        check(wrongVersion.version == WidgetSnapshot.VERSION, "版本不符应回退版本 1");
        check(wrongVersion.updatedAtMs == 0L && wrongVersion.fuelMl == -1,
                "版本不符应回退空快照");

        raw.putRaw(AppPrefs.KEY_WIDGET_STATE_JSON, "[]");
        check(store.load().updatedAtMs == 0L, "根节点非对象应回退空快照");

        raw.putRaw(AppPrefs.KEY_WIDGET_STATE_JSON, "{\"updatedAt\":9}");
        check(store.load().updatedAtMs == 0L, "缺少版本应回退空快照");
    }

    private static void testDecodeToleratesInvalidFields() {
        FakeKeyValueStore raw = new FakeKeyValueStore();
        WidgetStateStoreImpl store = new WidgetStateStoreImpl(raw, new FixedClock(1000L));
        raw.putRaw(AppPrefs.KEY_WIDGET_STATE_JSON,
                "{\"v\":1,\"updatedAt\":123,\"carConnected\":\"yes\",\"serviceAlive\":true,"
                        + "\"fuelMl\":\"x\",\"tankMl\":55000,\"rangeKm\":431,\"tyres\":["
                        + "{\"p\":0,\"mac\":\"AA:BB:CC:DD:EE:01\",\"kpa\":0,\"c\":-128,"
                        + "\"b\":150,\"alarm\":9,\"seen\":99},"
                        + "{\"p\":9,\"mac\":\"x\",\"kpa\":240},"
                        + "{\"p\":1,\"kpa\":-128},"
                        + "{\"p\":2,\"kpa\":241,\"c\":30,\"b\":80,\"alarm\":1,\"seen\":5}]}");

        WidgetSnapshot snapshot = store.load();
        check(snapshot.updatedAtMs == 123L, "时间戳");
        check(!snapshot.carConnected, "类型不符应回退 false");
        check(snapshot.serviceAlive, "服务状态");
        check(snapshot.fuelMl == -1, "类型不符油量回退 -1");
        check(snapshot.tankMl == 55000, "容量");
        check(snapshot.rangeKm == 431, "续航");
        check(Float.isNaN(snapshot.speedKph), "缺失车速应为 NaN");

        TyreState fl = snapshot.getTyre(0);
        check(fl.pressureKpa == TyreState.PRESSURE_UNKNOWN, "0 压视为无数据");
        check(fl.temperatureC == TyreState.TEMPERATURE_UNKNOWN, "-128 温度");
        check(fl.batteryPct == TyreState.BATTERY_UNKNOWN, "非法电量");
        check(fl.alarm == TyreState.ALARM_NONE, "非法告警级别");
        check("AA:BB:CC:DD:EE:01".equals(fl.mac), "MAC 保留");
        check(fl.lastSeenAt == 99L, "seen 保留");

        check(snapshot.getTyre(1).pressureKpa == TyreState.PRESSURE_UNKNOWN, "非法轮位忽略");
        check(snapshot.getTyre(1).mac.isEmpty(), "非法轮位不影响 1 号位");
        check(snapshot.getTyre(2).pressureKpa == 241, "RL 胎压");
        check(snapshot.getTyre(2).temperatureC == 30, "RL 温度");
        check(snapshot.getTyre(3).pressureKpa == TyreState.PRESSURE_UNKNOWN, "RR 缺失");
    }

    private static void testNanSpeedEncodedAsNull() {
        FakeKeyValueStore raw = new FakeKeyValueStore();
        WidgetStateStoreImpl store = new WidgetStateStoreImpl(raw, new FixedClock(1000L));
        VehicleSnapshot vehicle = new VehicleSnapshot(false, 570491138, 0, Float.NaN,
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, -1, 7000L, "未连接");
        store.updateVehicle(vehicle);

        String json = (String) raw.raw(AppPrefs.KEY_WIDGET_STATE_JSON);
        check(json.contains("\"speedKph\":null"), "NaN 车速应写为 null");
        check(json.contains("\"fuelMl\":-1"), "NaN 油量应为 -1");
        WidgetSnapshot snapshot = store.load();
        check(Float.isNaN(snapshot.speedKph), "回读仍为 NaN");
        check(snapshot.fuelMl == -1 && snapshot.tankMl == -1, "回读油量 -1");
    }

    private static void testStoreFailureDoesNotCrash() {
        FakeKeyValueStore writeFail = new FakeKeyValueStore();
        writeFail.failNextCommit = true;
        WidgetStateStoreImpl store = new WidgetStateStoreImpl(writeFail, new FixedClock(1000L));
        store.markServiceAlive(true, 1L);
        check(!store.load().serviceAlive, "提交失败不应生效");

        FakeKeyValueStore readFail = new FakeKeyValueStore();
        readFail.throwOnGet = true;
        WidgetStateStoreImpl failing = new WidgetStateStoreImpl(readFail, new FixedClock(1000L));
        check(failing.load().updatedAtMs == 0L, "读取异常应回退空快照");
        failing.updateVehicle(new VehicleSnapshot(true, 570491138, 0, 0f, 0f, 10f, 55f,
                18f, 100, 1L, null));
        check(failing.load().updatedAtMs == 0L, "读取异常后写入不崩溃");

        FakeKeyValueStore throwCommit = new FakeKeyValueStore();
        throwCommit.throwOnCommit = true;
        WidgetStateStoreImpl throwing = new WidgetStateStoreImpl(throwCommit,
                new FixedClock(1000L));
        throwing.markServiceAlive(true, 1L);
        check(!throwing.load().serviceAlive, "提交异常不应崩溃");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class FixedClock implements Clock {
        private final long now;

        FixedClock(long now) {
            this.now = now;
        }

        @Override
        public long now() {
            return now;
        }
    }
}
