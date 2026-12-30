package com.lynkco.e03app.tpms;

import com.lynkco.e03app.data.AppPrefs;
import com.lynkco.e03app.data.FakeKeyValueStore;
import com.lynkco.e03app.data.Settings;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** S2-4 TpmsConfigImporter L2 测试（纯 JVM）。 */
public final class TpmsConfigImporterTests {
    private TpmsConfigImporterTests() {
    }

    public static void run() throws Exception {
        testValidFourSensors();
        testValidMinimalOneSensor();
        testUnknownFieldsAndVehicleWarning();
        testUnknownProtocolFallback();
        testRejectSchema();
        testRejectVersion();
        testRejectJson();
        testRejectTooLarge();
        testSizeBoundary();
        testRejectSensors();
        testRejectPosition();
        testRejectMac();
        testApplySuccessPartialOverwrite();
        testApplyRejectedWhenNotParked();
        testApplyRollbackOnCommitFailure();
        testApplyRejectsInvalidResult();
        System.out.println("TpmsConfigImporterTests: 16 cases passed");
    }

    private static void testValidFourSensors() {
        TpmsConfigImporter.Result result = TpmsConfigImporter.parse(FOUR_SENSORS);
        check(result.ok, "合法 4 轮应通过");
        check(result.reasonCode == null && result.message == null, "成功结果无原因");
        check(result.configVersion == 1, "配置版本应为 1");
        check(result.sensors.size() == 4, "应有 4 个传感器");
        check(result.sensors.get(0).position == TpmsPosition.FL, "第 1 项 FL");
        check("AA:BB:CC:DD:EE:01".equals(result.sensors.get(0).mac), "FL MAC");
        check("左前".equals(result.sensors.get(0).name), "FL 名称");
        check("ble_tpms_v1".equals(result.sensors.get(0).protocol), "协议");
        check(!result.sensors.get(0).protocolFallback, "未回退");
        check(result.sensors.get(3).position == TpmsPosition.RR, "第 4 项 RR");
        check(result.warnings.isEmpty(), "无警告");
        check(result.rawJson.contains("\"schema\":\"e03-tpms-config\""), "保留原文");
    }

    private static void testValidMinimalOneSensor() {
        String json = "{\"schema\":\"e03-tpms-config\",\"version\":1,"
                + "\"sensors\":[{\"position\":\"FR\",\"mac\":\"aa:bb:cc:dd:ee:02\"}]}";
        TpmsConfigImporter.Result result = TpmsConfigImporter.parse(json);
        check(result.ok, "最小合法配置应通过");
        check(result.sensors.size() == 1, "1 个传感器");
        check("AA:BB:CC:DD:EE:02".equals(result.sensors.get(0).mac), "MAC 归一化大写");
        check("".equals(result.sensors.get(0).name), "缺省 name 为空");
        check("ble_tpms_v1".equals(result.sensors.get(0).protocol), "缺省协议为默认");
        check(!result.sensors.get(0).protocolFallback, "缺省协议不算回退");
        check(result.warnings.isEmpty(), "无警告");
    }

    private static void testUnknownFieldsAndVehicleWarning() {
        String json = "{\"schema\":\"e03-tpms-config\",\"version\":1,\"vehicle\":\"E02\","
                + "\"extra\":{\"a\":1},"
                + "\"sensors\":[{\"position\":\"FL\",\"mac\":\"AA:BB:CC:DD:EE:01\","
                + "\"foo\":\"bar\"}]}";
        TpmsConfigImporter.Result result = TpmsConfigImporter.parse(json);
        check(result.ok, "未知字段应忽略");
        check(result.hasWarning(TpmsConfigImporter.WARN_VEHICLE_MISMATCH), "车型不匹配仅提示");
        check(!result.hasWarning(TpmsConfigImporter.WARN_UNKNOWN_PROTOCOL), "协议无警告");

        String sameVehicle = json.replace("\"E02\"", "\"E03\"");
        TpmsConfigImporter.Result ok = TpmsConfigImporter.parse(sameVehicle);
        check(ok.ok && !ok.hasWarning(TpmsConfigImporter.WARN_VEHICLE_MISMATCH),
                "车型一致不应提示");
    }

    private static void testUnknownProtocolFallback() {
        String json = "{\"schema\":\"e03-tpms-config\",\"version\":1,"
                + "\"sensors\":[{\"position\":\"FL\",\"mac\":\"AA:BB:CC:DD:EE:01\","
                + "\"protocol\":\"ble_tpms_v9\"}]}";
        TpmsConfigImporter.Result result = TpmsConfigImporter.parse(json);
        check(result.ok, "未知协议应回退默认而非拒绝");
        check(result.hasWarning(TpmsConfigImporter.WARN_UNKNOWN_PROTOCOL), "应提示协议未知");
        check(result.sensors.get(0).protocolFallback, "应标记回退");
        check(TpmsConfigImporter.DEFAULT_PROTOCOL.equals(result.sensors.get(0).protocol),
                "生效协议应为默认值");
    }

    private static void testRejectSchema() {
        expectReject("{\"schema\":\"other\",\"version\":1,\"sensors\":["
                + "{\"position\":\"FL\",\"mac\":\"AA:BB:CC:DD:EE:01\"}]}",
                TpmsConfigImporter.ERR_SCHEMA);
        expectReject("{\"version\":1,\"sensors\":["
                + "{\"position\":\"FL\",\"mac\":\"AA:BB:CC:DD:EE:01\"}]}",
                TpmsConfigImporter.ERR_SCHEMA);
        expectReject("{\"schema\":123,\"version\":1,\"sensors\":["
                + "{\"position\":\"FL\",\"mac\":\"AA:BB:CC:DD:EE:01\"}]}",
                TpmsConfigImporter.ERR_SCHEMA);
    }

    private static void testRejectVersion() {
        expectReject("{\"schema\":\"e03-tpms-config\",\"version\":2,\"sensors\":["
                + "{\"position\":\"FL\",\"mac\":\"AA:BB:CC:DD:EE:01\"}]}",
                TpmsConfigImporter.ERR_VERSION);
        expectReject("{\"schema\":\"e03-tpms-config\",\"version\":\"1\",\"sensors\":["
                + "{\"position\":\"FL\",\"mac\":\"AA:BB:CC:DD:EE:01\"}]}",
                TpmsConfigImporter.ERR_VERSION);
        expectReject("{\"schema\":\"e03-tpms-config\",\"sensors\":["
                + "{\"position\":\"FL\",\"mac\":\"AA:BB:CC:DD:EE:01\"}]}",
                TpmsConfigImporter.ERR_VERSION);
        expectReject("{\"schema\":\"e03-tpms-config\",\"version\":1.5,\"sensors\":["
                + "{\"position\":\"FL\",\"mac\":\"AA:BB:CC:DD:EE:01\"}]}",
                TpmsConfigImporter.ERR_VERSION);
    }

    private static void testRejectJson() {
        expectReject("{", TpmsConfigImporter.ERR_JSON);
        expectReject("[]", TpmsConfigImporter.ERR_JSON);
        expectReject("{\"schema\":\"e03-tpms-config\",}", TpmsConfigImporter.ERR_JSON);
        expectReject(null, TpmsConfigImporter.ERR_JSON);

        byte[] badUtf8 = new byte[] {'{', (byte) 0xFF, '}'};
        TpmsConfigImporter.Result result = TpmsConfigImporter.parse(badUtf8);
        check(!result.ok && TpmsConfigImporter.ERR_JSON.equals(result.reasonCode),
                "非法 UTF-8 应拒绝");
    }

    private static void testRejectTooLarge() {
        byte[] tooLarge = new byte[TpmsConfigImporter.MAX_BYTES + 1];
        Arrays.fill(tooLarge, (byte) ' ');
        TpmsConfigImporter.Result result = TpmsConfigImporter.parse(tooLarge);
        check(!result.ok && TpmsConfigImporter.ERR_TOO_LARGE.equals(result.reasonCode),
                "超过 64KB 应拒绝");
        check(result.message != null && result.message.length() > 0, "应有原因文案");
    }

    private static void testSizeBoundary() {
        byte[] base = MINIMAL.getBytes(StandardCharsets.UTF_8);
        byte[] max = new byte[TpmsConfigImporter.MAX_BYTES];
        Arrays.fill(max, (byte) ' ');
        System.arraycopy(base, 0, max, 0, base.length);
        TpmsConfigImporter.Result exact = TpmsConfigImporter.parse(max);
        check(exact.ok, "恰好 64KB（含尾随空白）应接受");
        check(exact.sensors.size() == 1, "边界配置应解析出 1 项");
    }

    private static void testRejectSensors() {
        expectReject("{\"schema\":\"e03-tpms-config\",\"version\":1}", TpmsConfigImporter.ERR_SENSORS);
        expectReject("{\"schema\":\"e03-tpms-config\",\"version\":1,\"sensors\":[]}",
                TpmsConfigImporter.ERR_SENSORS);
        expectReject("{\"schema\":\"e03-tpms-config\",\"version\":1,\"sensors\":{}}",
                TpmsConfigImporter.ERR_SENSORS);
        expectReject("{\"schema\":\"e03-tpms-config\",\"version\":1,\"sensors\":[\"x\"]}",
                TpmsConfigImporter.ERR_SENSORS);
        StringBuilder five = new StringBuilder("{\"schema\":\"e03-tpms-config\",\"version\":1,"
                + "\"sensors\":[");
        String[] positions = {"FL", "FR", "RL", "RR", "FL"};
        for (int i = 0; i < positions.length; i++) {
            if (i > 0) {
                five.append(',');
            }
            five.append("{\"position\":\"").append(positions[i])
                    .append("\",\"mac\":\"AA:BB:CC:DD:EE:0").append(i + 1).append("\"}");
        }
        five.append("]}");
        expectReject(five.toString(), TpmsConfigImporter.ERR_SENSORS);
    }

    private static void testRejectPosition() {
        expectReject("{\"schema\":\"e03-tpms-config\",\"version\":1,\"sensors\":["
                + "{\"position\":\"XX\",\"mac\":\"AA:BB:CC:DD:EE:01\"}]}",
                TpmsConfigImporter.ERR_POSITION);
        expectReject("{\"schema\":\"e03-tpms-config\",\"version\":1,\"sensors\":["
                + "{\"position\":\"fl\",\"mac\":\"AA:BB:CC:DD:EE:01\"}]}",
                TpmsConfigImporter.ERR_POSITION);
        expectReject("{\"schema\":\"e03-tpms-config\",\"version\":1,\"sensors\":["
                + "{\"mac\":\"AA:BB:CC:DD:EE:01\"}]}",
                TpmsConfigImporter.ERR_POSITION);
        expectReject("{\"schema\":\"e03-tpms-config\",\"version\":1,\"sensors\":["
                + "{\"position\":\"FL\",\"mac\":\"AA:BB:CC:DD:EE:01\"},"
                + "{\"position\":\"FL\",\"mac\":\"AA:BB:CC:DD:EE:02\"}]}",
                TpmsConfigImporter.ERR_DUPLICATE_POSITION);
    }

    private static void testRejectMac() {
        expectReject("{\"schema\":\"e03-tpms-config\",\"version\":1,\"sensors\":["
                + "{\"position\":\"FL\",\"mac\":\"AA:BB:CC:DD:EE\"}]}",
                TpmsConfigImporter.ERR_MAC);
        expectReject("{\"schema\":\"e03-tpms-config\",\"version\":1,\"sensors\":["
                + "{\"position\":\"FL\",\"mac\":\"GG:BB:CC:DD:EE:01\"}]}",
                TpmsConfigImporter.ERR_MAC);
        expectReject("{\"schema\":\"e03-tpms-config\",\"version\":1,\"sensors\":["
                + "{\"position\":\"FL\"}]}",
                TpmsConfigImporter.ERR_MAC);
        expectReject("{\"schema\":\"e03-tpms-config\",\"version\":1,\"sensors\":["
                + "{\"position\":\"FL\",\"mac\":\"aa:bb:cc:dd:ee:01\"},"
                + "{\"position\":\"FR\",\"mac\":\"AA:BB:CC:DD:EE:01\"}]}",
                TpmsConfigImporter.ERR_DUPLICATE_MAC);
    }

    private static void testApplySuccessPartialOverwrite() {
        FakeKeyValueStore store = new FakeKeyValueStore();
        Settings settings = new Settings(store);
        settings.setTpmsMac(TpmsPosition.FL, "AA:BB:CC:DD:EE:01");
        settings.setTpmsMac(TpmsPosition.FR, "AA:BB:CC:DD:EE:02");

        String json = "{\"schema\":\"e03-tpms-config\",\"version\":1,\"sensors\":["
                + "{\"position\":\"FL\",\"mac\":\"11:11:11:11:11:11\"},"
                + "{\"position\":\"RL\",\"mac\":\"33:33:33:33:33:33\"}]}";
        TpmsConfigImporter.Result result = TpmsConfigImporter.parse(json);
        check(result.ok, "解析应通过");
        check(TpmsConfigImporter.apply(result, settings, 0f), "驻车应应用成功");

        check("11:11:11:11:11:11".equals(settings.getTpmsMac(TpmsPosition.FL)), "FL 应覆盖");
        check("AA:BB:CC:DD:EE:02".equals(settings.getTpmsMac(TpmsPosition.FR)), "FR 应保留");
        check("33:33:33:33:33:33".equals(settings.getTpmsMac(TpmsPosition.RL)), "RL 应写入");
        check("".equals(settings.getTpmsMac(TpmsPosition.RR)), "RR 未提供应保持未绑定");
        check(AppPrefs.SOURCE_QUICK.equals(settings.getTpmsPairingSource()), "来源应为 quick");
        check(settings.getTpmsConfigVersion() == 1, "配置版本应为 1");
    }

    private static void testApplyRejectedWhenNotParked() {
        FakeKeyValueStore store = new FakeKeyValueStore();
        Settings settings = new Settings(store);
        settings.setTpmsMac(TpmsPosition.FL, "AA:BB:CC:DD:EE:01");
        TpmsConfigImporter.Result result = TpmsConfigImporter.parse(MINIMAL);

        check(!TpmsConfigImporter.apply(result, settings, 12f), "行驶中应拒绝");
        check(!TpmsConfigImporter.apply(result, settings, 1f), "车速 >=1 应拒绝");
        check(!TpmsConfigImporter.apply(result, settings, null), "车速不可读应拒绝");
        check(!TpmsConfigImporter.apply(result, settings, Float.NaN), "车速 NaN 应拒绝");
        check(!TpmsConfigImporter.apply(result, settings, -1f), "负车速应拒绝");
        check("AA:BB:CC:DD:EE:01".equals(settings.getTpmsMac(TpmsPosition.FL)), "绑定不变");
        check("none".equals(settings.getTpmsPairingSource()), "来源不变");
        check(settings.getTpmsConfigVersion() == 0, "版本不变");
    }

    private static void testApplyRollbackOnCommitFailure() {
        FakeKeyValueStore store = new FakeKeyValueStore();
        Settings settings = new Settings(store);
        settings.setTpmsMac(TpmsPosition.FL, "AA:BB:CC:DD:EE:01");
        settings.setTpmsPairingSource("manual");
        settings.setTpmsConfigVersion(1);

        store.failNextCommit = true;
        String json = "{\"schema\":\"e03-tpms-config\",\"version\":1,\"sensors\":["
                + "{\"position\":\"FL\",\"mac\":\"99:99:99:99:99:99\"},"
                + "{\"position\":\"FR\",\"mac\":\"88:88:88:88:88:88\"}]}";
        TpmsConfigImporter.Result result = TpmsConfigImporter.parse(json);
        check(result.ok, "解析应通过");
        check(!TpmsConfigImporter.apply(result, settings, 0f), "提交失败应返回 false");
        check("AA:BB:CC:DD:EE:01".equals(settings.getTpmsMac(TpmsPosition.FL)), "FL 应回滚");
        check("".equals(settings.getTpmsMac(TpmsPosition.FR)), "FR 应保持未绑定");
        check("manual".equals(settings.getTpmsPairingSource()), "来源应回滚");
        check(settings.getTpmsConfigVersion() == 1, "版本应回滚");
    }

    private static void testApplyRejectsInvalidResult() {
        FakeKeyValueStore store = new FakeKeyValueStore();
        Settings settings = new Settings(store);
        TpmsConfigImporter.Result invalid = TpmsConfigImporter.parse("{bad");
        check(!TpmsConfigImporter.apply(invalid, settings, 0f), "失败结果不得应用");
        check(!TpmsConfigImporter.apply(null, settings, 0f), "null 结果不得应用");
        check(!TpmsConfigImporter.apply(TpmsConfigImporter.parse(MINIMAL), null, 0f),
                "null settings 不得应用");
    }

    private static void expectReject(String json, String reason) {
        TpmsConfigImporter.Result result = TpmsConfigImporter.parse(json);
        check(!result.ok, "应拒绝: " + json);
        check(reason.equals(result.reasonCode), "原因应为 " + reason + "，实际 " + result.reasonCode);
        check(result.message != null && result.message.length() > 0, "应给出原因文案");
        check(result.sensors.isEmpty(), "拒绝结果不应包含传感器");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final String MINIMAL = "{\"schema\":\"e03-tpms-config\",\"version\":1,"
            + "\"sensors\":[{\"position\":\"FL\",\"mac\":\"AA:BB:CC:DD:EE:01\"}]}";

    private static final String FOUR_SENSORS = "{\"schema\":\"e03-tpms-config\",\"version\":1,"
            + "\"vehicle\":\"E03\",\"sensors\":["
            + "{\"position\":\"FL\",\"mac\":\"AA:BB:CC:DD:EE:01\",\"name\":\"左前\","
            + "\"protocol\":\"ble_tpms_v1\"},"
            + "{\"position\":\"FR\",\"mac\":\"AA:BB:CC:DD:EE:02\",\"name\":\"右前\","
            + "\"protocol\":\"ble_tpms_v1\"},"
            + "{\"position\":\"RL\",\"mac\":\"AA:BB:CC:DD:EE:03\",\"name\":\"左后\","
            + "\"protocol\":\"ble_tpms_v1\"},"
            + "{\"position\":\"RR\",\"mac\":\"AA:BB:CC:DD:EE:04\",\"name\":\"右后\","
            + "\"protocol\":\"ble_tpms_v1\"}]}";
}
