package com.lynkco.e03app.data;

import com.lynkco.e03app.car.CarConstants;
import com.lynkco.e03app.car.DriveModeSettings;
import com.lynkco.e03app.tpms.TpmsPosition;

import java.util.EnumMap;
import java.util.Map;

/** P0 Settings/AppPrefs L2 测试（纯 JVM）。 */
public final class SettingsTests {
    private SettingsTests() {
    }

    public static void run() throws Exception {
        testDefaults();
        testRoundTrip();
        testInvalidSettersRejected();
        testInvalidStoredValuesFallBack();
        testDriveModeSettingsAdapter();
        testApplyBindingsPartialOverwrite();
        testApplyBindingsRollback();
        testApplyBindingsRejectsInvalidInput();
        testStoreFailureFallback();
        System.out.println("SettingsTests: 9 cases passed");
    }

    private static void testDefaults() {
        Settings settings = new Settings(new FakeKeyValueStore());
        check(settings.isRestoreLastDriveMode(), "恢复上次模式默认开启");
        check(settings.getLastDriveMode() == AppPrefs.DEFAULT_LAST_DRIVE_MODE, "上次模式默认舒适");
        check(!settings.isIssGuardEnabled(), "ISS 守护默认关闭");
        check(settings.getTankCapacityL() == 50, "油箱容量默认 50");
        check(settings.isTankCapacityOverride(), "油箱标定覆盖默认开启");
        check("bar".equals(settings.getTpmsUnit()), "单位默认 bar");
        check(Math.abs(settings.getTpmsLowThresholdBar() - 2.0f) < 0.001f, "低压阈值默认 2.0");
        check(Math.abs(settings.getTpmsHighThresholdBar() - 3.2f) < 0.001f, "高压阈值默认 3.2");
        for (TpmsPosition position : TpmsPosition.values()) {
            check("".equals(settings.getTpmsMac(position)), "MAC 默认空: " + position);
        }
        check("none".equals(settings.getTpmsPairingSource()), "来源默认 none");
        check(settings.getTpmsConfigVersion() == 0, "配置版本默认 0");
        check("".equals(settings.getWidgetStateJson()), "小工具 JSON 默认空");
        check(settings.getPrefsVersion() == 1, "prefs_version 默认 1");
    }

    private static void testRoundTrip() {
        FakeKeyValueStore store = new FakeKeyValueStore();
        Settings settings = new Settings(store);
        check(settings.setRestoreLastDriveMode(false), "写恢复开关");
        check(settings.setLastDriveMode(CarConstants.MODE_SPORT), "写上次模式");
        check(settings.setIssGuardEnabled(true), "写 ISS 守护");
        check(settings.setTankCapacityL(60), "写油箱容量");
        check(settings.setTankCapacityOverride(false), "写油箱覆盖开关");
        check(settings.setTpmsUnit("psi"), "写单位");
        check(settings.setTpmsLowThresholdBar(1.8f), "写低压阈值");
        check(settings.setTpmsHighThresholdBar(3.5f), "写高压阈值");
        check(settings.setTpmsMac(TpmsPosition.FL, "aa:bb:cc:dd:ee:01"), "写 FL MAC");
        check(settings.setTpmsMac(TpmsPosition.RR, "AA:BB:CC:DD:EE:04"), "写 RR MAC");
        check(settings.setTpmsPairingSource("manual"), "写来源");
        check(settings.setTpmsConfigVersion(1), "写配置版本");
        check(settings.setWidgetStateJson("{\"v\":1}"), "写小工具 JSON");
        check(settings.setPrefsVersion(2), "写 prefs 版本");

        check(!settings.isRestoreLastDriveMode(), "读恢复开关");
        check(settings.getLastDriveMode() == CarConstants.MODE_SPORT, "读上次模式");
        check(settings.isIssGuardEnabled(), "读 ISS 守护");
        check(settings.getTankCapacityL() == 60, "读油箱容量");
        check(!settings.isTankCapacityOverride(), "读油箱覆盖开关");
        check("psi".equals(settings.getTpmsUnit()), "读单位");
        check(Math.abs(settings.getTpmsLowThresholdBar() - 1.8f) < 0.001f, "读低压阈值");
        check(Math.abs(settings.getTpmsHighThresholdBar() - 3.5f) < 0.001f, "读高压阈值");
        check("AA:BB:CC:DD:EE:01".equals(settings.getTpmsMac(TpmsPosition.FL)),
                "MAC 应归一化为大写");
        check("AA:BB:CC:DD:EE:04".equals(settings.getTpmsMac(TpmsPosition.RR)), "读 RR MAC");
        check("".equals(settings.getTpmsMac(TpmsPosition.FR)), "未写轮位为空");
        check("manual".equals(settings.getTpmsPairingSource()), "读来源");
        check(settings.getTpmsConfigVersion() == 1, "读配置版本");
        check("{\"v\":1}".equals(settings.getWidgetStateJson()), "读小工具 JSON");
        check(settings.getPrefsVersion() == 2, "读 prefs 版本");
    }

    private static void testInvalidSettersRejected() {
        FakeKeyValueStore store = new FakeKeyValueStore();
        Settings settings = new Settings(store);
        settings.setLastDriveMode(CarConstants.MODE_ECO);
        settings.setTankCapacityL(60);
        settings.setTpmsUnit("psi");
        settings.setTpmsLowThresholdBar(1.8f);
        settings.setTpmsHighThresholdBar(3.5f);
        settings.setTpmsMac(TpmsPosition.FL, "AA:BB:CC:DD:EE:01");
        settings.setTpmsPairingSource("quick");
        settings.setTpmsConfigVersion(1);

        check(!settings.setLastDriveMode(999), "非法上次模式应拒绝");
        check(!settings.setLastDriveMode(CarConstants.MODE_UNKNOWN), "未知模式应拒绝");
        check(!settings.setTankCapacityL(39), "油箱容量低于 40L 应拒绝");
        check(!settings.setTankCapacityL(81), "油箱容量高于 80L 应拒绝");
        check(!settings.setTankCapacityL(5), "油箱容量过小应拒绝");
        check(!settings.setTankCapacityL(200), "油箱容量过大应拒绝");
        check(!settings.setTpmsUnit("PSI"), "非法单位应拒绝");
        check(!settings.setTpmsLowThresholdBar(Float.NaN), "NaN 阈值应拒绝");
        check(!settings.setTpmsLowThresholdBar(0f), "0 阈值应拒绝");
        check(!settings.setTpmsHighThresholdBar(Float.POSITIVE_INFINITY), "无穷阈值应拒绝");
        check(!settings.setTpmsMac(TpmsPosition.FL, "AA:BB:CC:DD:EE"), "非法 MAC 应拒绝");
        check(!settings.setTpmsPairingSource("auto"), "非法来源应拒绝");
        check(!settings.setTpmsConfigVersion(-1), "负版本应拒绝");
        check(!settings.setPrefsVersion(-1), "负 prefs 版本应拒绝");

        check(settings.getLastDriveMode() == CarConstants.MODE_ECO, "旧上次模式应保留");
        check(settings.getTankCapacityL() == 60, "旧容量应保留");
        check("psi".equals(settings.getTpmsUnit()), "旧单位应保留");
        check("AA:BB:CC:DD:EE:01".equals(settings.getTpmsMac(TpmsPosition.FL)),
                "旧 MAC 应保留");
        check("quick".equals(settings.getTpmsPairingSource()), "旧来源应保留");
        check(settings.getTpmsConfigVersion() == 1, "旧版本应保留");

        check(settings.setTpmsMac(TpmsPosition.FL, null), "null 清除绑定");
        check("".equals(settings.getTpmsMac(TpmsPosition.FL)), "清除后应为空");
        check(!store.values.containsKey(AppPrefs.KEY_TPMS_MAC_FL), "清除应移除键");
    }

    private static void testInvalidStoredValuesFallBack() {
        FakeKeyValueStore store = new FakeKeyValueStore();
        store.putRaw(AppPrefs.KEY_LAST_DRIVE_MODE, Integer.valueOf(999));
        store.putRaw(AppPrefs.KEY_TANK_CAPACITY_L, Integer.valueOf(5));
        store.putRaw(AppPrefs.KEY_TPMS_UNIT, "kg");
        store.putRaw(AppPrefs.KEY_TPMS_LOW_THRESHOLD_BAR, Float.valueOf(-1f));
        store.putRaw(AppPrefs.KEY_TPMS_HIGH_THRESHOLD_BAR, Float.valueOf(0f));
        store.putRaw(AppPrefs.KEY_TPMS_MAC_FL, "bad-mac");
        store.putRaw(AppPrefs.KEY_TPMS_PAIRING_SOURCE, "auto");
        store.putRaw(AppPrefs.KEY_TPMS_CONFIG_VERSION, Integer.valueOf(-5));
        Settings settings = new Settings(store);

        check(settings.getLastDriveMode() == AppPrefs.DEFAULT_LAST_DRIVE_MODE,
                "非法上次模式应回退默认");
        check(settings.getTankCapacityL() == 50, "非法容量应回退默认 50");
        check("bar".equals(settings.getTpmsUnit()), "非法单位应回退默认");
        check(Math.abs(settings.getTpmsLowThresholdBar() - 2.0f) < 0.001f,
                "非法低压阈值应回退默认");
        check(Math.abs(settings.getTpmsHighThresholdBar() - 3.2f) < 0.001f,
                "非法高压阈值应回退默认");
        check("".equals(settings.getTpmsMac(TpmsPosition.FL)), "非法 MAC 应回退空");
        check("none".equals(settings.getTpmsPairingSource()), "非法来源应回退 none");
        check(settings.getTpmsConfigVersion() == 0, "负配置版本应回退 0");

        FakeKeyValueStore wrongTypes = new FakeKeyValueStore();
        wrongTypes.putRaw(AppPrefs.KEY_RESTORE_LAST_DRIVE_MODE, "true");
        wrongTypes.putRaw(AppPrefs.KEY_TANK_CAPACITY_L, "60");
        wrongTypes.putRaw(AppPrefs.KEY_TPMS_UNIT, Integer.valueOf(1));
        Settings typed = new Settings(wrongTypes);
        check(typed.isRestoreLastDriveMode(), "类型不符应回退默认 true");
        check(typed.getTankCapacityL() == 50, "类型不符应回退默认容量 50");
        check("bar".equals(typed.getTpmsUnit()), "类型不符应回退默认单位");

        FakeKeyValueStore legacy = new FakeKeyValueStore();
        legacy.putRaw(AppPrefs.KEY_DRIVE_TARGET_MODE, Integer.valueOf(CarConstants.MODE_ECO));
        Settings migrated = new Settings(legacy);
        check(migrated.getLastDriveMode() == CarConstants.MODE_ECO,
                "last_drive_mode 缺失时应回退旧 drive_target_mode");
    }

    private static void testDriveModeSettingsAdapter() {
        FakeKeyValueStore store = new FakeKeyValueStore();
        DriveModeSettings settings = new Settings(store);
        settings.setRestoreEnabled(false);
        settings.setLastMode(CarConstants.MODE_ECO);
        check(!settings.isRestoreEnabled(), "DriveModeSettings 恢复开关应持久化");
        check(settings.getLastMode() == CarConstants.MODE_ECO, "DriveModeSettings 上次模式应持久化");
        check(Boolean.FALSE.equals(store.values.get(AppPrefs.KEY_RESTORE_LAST_DRIVE_MODE)),
                "应写入契约键 restore_last_drive_mode");
        check(Integer.valueOf(CarConstants.MODE_ECO)
                .equals(store.values.get(AppPrefs.KEY_LAST_DRIVE_MODE)),
                "应写入契约键 last_drive_mode");
    }

    private static void testApplyBindingsPartialOverwrite() {
        FakeKeyValueStore store = new FakeKeyValueStore();
        Settings settings = new Settings(store);
        settings.setTpmsMac(TpmsPosition.FL, "AA:BB:CC:DD:EE:01");
        settings.setTpmsMac(TpmsPosition.FR, "AA:BB:CC:DD:EE:02");
        settings.setTpmsPairingSource("manual");

        Map<TpmsPosition, String> bindings = new EnumMap<TpmsPosition, String>(TpmsPosition.class);
        bindings.put(TpmsPosition.FL, "11:11:11:11:11:11");
        bindings.put(TpmsPosition.RL, "33:33:33:33:33:33");
        check(settings.applyTpmsBindings(bindings, AppPrefs.SOURCE_QUICK, 1), "原子应用应成功");

        check("11:11:11:11:11:11".equals(settings.getTpmsMac(TpmsPosition.FL)), "FL 应覆盖");
        check("AA:BB:CC:DD:EE:02".equals(settings.getTpmsMac(TpmsPosition.FR)), "未提供轮位应保留");
        check("33:33:33:33:33:33".equals(settings.getTpmsMac(TpmsPosition.RL)), "RL 应写入");
        check("".equals(settings.getTpmsMac(TpmsPosition.RR)), "RR 仍为空");
        check("quick".equals(settings.getTpmsPairingSource()), "来源应为 quick");
        check(settings.getTpmsConfigVersion() == 1, "配置版本应为 1");
    }

    private static void testApplyBindingsRollback() {
        FakeKeyValueStore store = new FakeKeyValueStore();
        Settings settings = new Settings(store);
        settings.setTpmsMac(TpmsPosition.FL, "AA:BB:CC:DD:EE:01");
        settings.setTpmsPairingSource("manual");
        settings.setTpmsConfigVersion(1);

        store.failNextCommit = true;
        Map<TpmsPosition, String> bindings = new EnumMap<TpmsPosition, String>(TpmsPosition.class);
        bindings.put(TpmsPosition.FL, "99:99:99:99:99:99");
        bindings.put(TpmsPosition.FR, "88:88:88:88:88:88");
        check(!settings.applyTpmsBindings(bindings, AppPrefs.SOURCE_QUICK, 1),
                "提交失败应返回 false");

        check("AA:BB:CC:DD:EE:01".equals(settings.getTpmsMac(TpmsPosition.FL)), "回滚 FL 旧值");
        check("".equals(settings.getTpmsMac(TpmsPosition.FR)), "回滚后 FR 应不存在");
        check("manual".equals(settings.getTpmsPairingSource()), "回滚来源");
        check(settings.getTpmsConfigVersion() == 1, "回滚配置版本");
    }

    private static void testApplyBindingsRejectsInvalidInput() {
        FakeKeyValueStore store = new FakeKeyValueStore();
        Settings settings = new Settings(store);
        settings.setTpmsMac(TpmsPosition.FL, "AA:BB:CC:DD:EE:01");
        int commitsBefore = store.commitCount;

        Map<TpmsPosition, String> badMac = new EnumMap<TpmsPosition, String>(TpmsPosition.class);
        badMac.put(TpmsPosition.FL, "not-a-mac");
        check(!settings.applyTpmsBindings(badMac, AppPrefs.SOURCE_QUICK, 1), "非法 MAC 拒绝");

        Map<TpmsPosition, String> good = new EnumMap<TpmsPosition, String>(TpmsPosition.class);
        good.put(TpmsPosition.FL, "11:11:11:11:11:11");
        check(!settings.applyTpmsBindings(good, "auto", 1), "非法来源拒绝");
        check(!settings.applyTpmsBindings(good, AppPrefs.SOURCE_QUICK, -1), "负版本拒绝");
        check(!settings.applyTpmsBindings(null, AppPrefs.SOURCE_QUICK, 1), "null 绑定拒绝");

        check(store.commitCount == commitsBefore, "拒绝时不得提交任何写入");
        check("AA:BB:CC:DD:EE:01".equals(settings.getTpmsMac(TpmsPosition.FL)), "旧绑定不变");
    }

    private static void testStoreFailureFallback() {
        FakeKeyValueStore store = new FakeKeyValueStore();
        store.throwOnGet = true;
        Settings settings = new Settings(store);
        check(settings.isRestoreLastDriveMode(), "读取异常应回退默认 true");
        check(settings.getTankCapacityL() == 50, "读取异常应回退容量 50");
        check(settings.isTankCapacityOverride(), "读取异常应回退覆盖默认 true");
        check("bar".equals(settings.getTpmsUnit()), "读取异常应回退单位");
        check("".equals(settings.getTpmsMac(TpmsPosition.FL)), "读取异常应回退空 MAC");

        FakeKeyValueStore writeFail = new FakeKeyValueStore();
        writeFail.throwOnCommit = true;
        Settings failing = new Settings(writeFail);
        check(!failing.setRestoreLastDriveMode(true), "提交异常应返回 false");
        check(!failing.setTpmsMac(TpmsPosition.FL, "AA:BB:CC:DD:EE:01"), "提交异常应返回 false");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
