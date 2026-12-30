package com.lynkco.e03app.tpms;

import com.lynkco.e03app.data.AppPrefs;
import com.lynkco.e03app.data.FakeKeyValueStore;
import com.lynkco.e03app.data.Settings;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** S2-4 快速配置预览与配对审计 L2 测试（纯 JVM）。 */
public final class TpmsImportPreviewTests {
    private TpmsImportPreviewTests() {
    }

    public static void run() {
        testPreviewFourSensors();
        testPreviewDefaultsAndWarnings();
        testPreviewInvalidResult();
        testPreviewUnknownWarningPreserved();
        testConfirmAccepted();
        testConfirmNotParkedOrUnreadable();
        testConfirmStorageFailure();
        testConfirmNullSettings();
        testAuditSummarizeAndOrder();
        System.out.println("TpmsImportPreviewTests: 97 assertions passed");
    }

    private static void testPreviewFourSensors() {
        TpmsConfigImporter.Result result = TpmsConfigImporter.parse(FOUR_SENSORS);
        check(result.ok, "合规 4 轮解析通过");
        TpmsImportPreview preview = TpmsImportPreview.from(result);
        check(preview != null, "合法结果应可预览");
        check(preview.rows.size() == 4, "应有 4 行预览");
        TpmsImportPreview.Row first = preview.rows.get(0);
        check(first.position == TpmsPosition.FL, "第 1 行 FL");
        check("左前".equals(first.positionLabel), "FL 轮位标签");
        check("左前".equals(first.displayName), "FL 显示名取配置名");
        check("AA:BB:CC:DD:EE:01".equals(first.mac), "FL MAC");
        check("ble_tpms_v1".equals(first.protocol), "FL 协议");
        check(!first.protocolFallback, "FL 未回退");
        TpmsImportPreview.Row last = preview.rows.get(3);
        check(last.position == TpmsPosition.RR, "第 4 行 RR");
        check("右后".equals(last.positionLabel), "RR 轮位标签");
        check("右后".equals(last.displayName), "RR 显示名");
        check("AA:BB:CC:DD:EE:04".equals(last.mac), "RR MAC");
        check(preview.warnings.isEmpty(), "合法配置无警告");
    }

    private static void testPreviewDefaultsAndWarnings() {
        String json = "{\"schema\":\"e03-tpms-config\",\"version\":1,\"vehicle\":\"E02\","
                + "\"sensors\":["
                + "{\"position\":\"FL\",\"mac\":\"aa:bb:cc:dd:ee:01\",\"protocol\":\"ble_tpms_v9\"},"
                + "{\"position\":\"FR\",\"mac\":\"AA:BB:CC:DD:EE:02\",\"name\":\"  \"}]}";
        TpmsConfigImporter.Result result = TpmsConfigImporter.parse(json);
        check(result.ok, "未知协议应回退而非拒绝");
        TpmsImportPreview preview = TpmsImportPreview.from(result);
        check(preview != null, "应可预览");
        check(preview.rows.size() == 2, "应有两行");
        check("左前".equals(preview.rows.get(0).displayName), "缺省名称回退轮位标签");
        check("AA:BB:CC:DD:EE:01".equals(preview.rows.get(0).mac), "MAC 归一化大写");
        check("ble_tpms_v1".equals(preview.rows.get(0).protocol), "协议回退默认");
        check(preview.rows.get(0).protocolFallback, "标记协议回退");
        check("右前".equals(preview.rows.get(1).displayName), "空白名称回退轮位标签");
        check(!preview.rows.get(1).protocolFallback, "缺省协议不算回退");
        check(preview.warnings.size() == 2, "应有 2 条警告");
        check(preview.warnings.contains(TpmsImportPreview.WARN_UNKNOWN_PROTOCOL_TEXT),
                "包含未知协议回退提示");
        check(preview.warnings.contains(TpmsImportPreview.WARN_VEHICLE_MISMATCH_TEXT),
                "包含车型不一致提示");
    }

    private static void testPreviewInvalidResult() {
        check(TpmsImportPreview.from(TpmsConfigImporter.parse("{bad")) == null,
                "非法结果不可预览");
        check(TpmsImportPreview.from(null) == null, "null 结果不可预览");
    }

    private static void testPreviewUnknownWarningPreserved() {
        TpmsConfigImporter.Sensor sensor = new TpmsConfigImporter.Sensor(
                TpmsPosition.RR, "AA:BB:CC:DD:EE:04", "", "ble_tpms_v1", false);
        List<TpmsConfigImporter.Sensor> sensors = Collections.singletonList(sensor);
        List<String> codes = Arrays.asList("custom_code", "custom_code2");
        TpmsConfigImporter.Result custom = new TpmsConfigImporter.Result(
                true, null, null, sensors, codes, "{}", 1);
        TpmsImportPreview preview = TpmsImportPreview.from(custom);
        check(preview != null, "自定义结果可预览");
        check(preview.rows.size() == 1, "1 行");
        check("右后".equals(preview.rows.get(0).displayName), "空名回退轮位标签");
        check(preview.warnings.size() == 2, "保留未知警告码");
        check("警告：custom_code".equals(preview.warnings.get(0)), "未知警告码前缀");
        check("警告：custom_code2".equals(preview.warnings.get(1)), "未知警告码原样保留");
    }

    private static void testConfirmAccepted() {
        FakeKeyValueStore store = new FakeKeyValueStore();
        Settings settings = new Settings(store);
        settings.setTpmsMac(TpmsPosition.FL, "AA:BB:CC:DD:EE:01");
        settings.setTpmsMac(TpmsPosition.FR, "AA:BB:CC:DD:EE:02");
        TpmsImportPreview preview = TpmsImportPreview.from(
                TpmsConfigImporter.parse(FOUR_SENSORS_NEW));
        check(preview != null, "预览成功");
        TpmsPairingAudit audit = preview.confirm(settings, 0f, 12L);
        check(audit.accepted, "驻车应应用成功");
        check(audit.reasonCode == null, "成功无原因码");
        check(AppPrefs.SOURCE_QUICK.equals(audit.source), "来源 quick");
        check(audit.before.size() == 2, "审计 before 含旧绑定 2 项");
        check("AA:BB:CC:DD:EE:01".equals(audit.before.get(TpmsPosition.FL)), "before FL");
        check(audit.target.size() == 4, "审计 target 含新配置 4 项");
        check(audit.after.size() == 4, "审计 after 含 4 项");
        check("11:11:11:11:11:11".equals(audit.after.get(TpmsPosition.FL)), "after FL 覆盖");
        check("22:22:22:22:22:22".equals(audit.after.get(TpmsPosition.FR)), "after FR 覆盖");
        check("11:11:11:11:11:11".equals(settings.getTpmsMac(TpmsPosition.FL)), "FL 写入");
        check("22:22:22:22:22:22".equals(settings.getTpmsMac(TpmsPosition.FR)), "FR 写入");
        check("33:33:33:33:33:33".equals(settings.getTpmsMac(TpmsPosition.RL)), "RL 写入");
        check(AppPrefs.SOURCE_QUICK.equals(settings.getTpmsPairingSource()), "设置来源 quick");
        check(settings.getTpmsConfigVersion() == 1, "配置版本 1");
        String line = audit.format();
        check(line.startsWith("AUDIT_PAIR source=quick"), "审计带头与来源");
        check(line.contains("before=FL=AA:BB:CC:DD:EE:01,FR=AA:BB:CC:DD:EE:02"),
                "审计 before 摘要");
        check(line.contains("target=FL=11:11:11:11:11:11,FR=22:22:22:22:22:22,"
                        + "RL=33:33:33:33:33:33,RR=44:44:44:44:44:44"),
                "审计 target 摘要");
        check(line.contains("accepted=true"), "审计 accepted");
        check(line.contains("after=FL=11:11:11:11:11:11,FR=22:22:22:22:22:22,"
                        + "RL=33:33:33:33:33:33,RR=44:44:44:44:44:44"),
                "审计 after 摘要");
        check(line.contains("elapsedMs=12"), "审计耗时");
        check(line.contains("reason=none"), "审计原因 none");
    }

    private static void testConfirmNotParkedOrUnreadable() {
        FakeKeyValueStore store = new FakeKeyValueStore();
        Settings settings = new Settings(store);
        settings.setTpmsMac(TpmsPosition.FL, "AA:BB:CC:DD:EE:01");
        TpmsImportPreview preview = TpmsImportPreview.from(
                TpmsConfigImporter.parse(MINIMAL_NEW_FL));
        check(preview != null, "预览成功");
        Float[] speeds = {12f, 1f, null, Float.NaN, -1f};
        TpmsPairingAudit lastAudit = null;
        for (Float speed : speeds) {
            TpmsPairingAudit audit = preview.confirm(settings, speed, 7L);
            lastAudit = audit;
            check(!audit.accepted, "非驻车应拒绝 speed=" + speed);
            check(TpmsConfigImporter.ERR_NOT_PARKED.equals(audit.reasonCode),
                    "原因应为 notParked speed=" + speed);
        }
        check("AA:BB:CC:DD:EE:01".equals(settings.getTpmsMac(TpmsPosition.FL)),
                "拒绝后 FL 绑定不变");
        check(AppPrefs.SOURCE_NONE.equals(settings.getTpmsPairingSource()),
                "拒绝后来源不变");
        check(settings.getTpmsConfigVersion() == 0, "拒绝后版本不变");
        check("AA:BB:CC:DD:EE:01".equals(lastAudit.before.get(TpmsPosition.FL)),
                "审计 before");
        check("AA:BB:CC:DD:EE:01".equals(lastAudit.after.get(TpmsPosition.FL)),
                "审计 after 与 before 一致");
        check("99:99:99:99:99:99".equals(lastAudit.target.get(TpmsPosition.FL)),
                "审计 target 记录请求绑定");
        check(lastAudit.format().contains("accepted=false"), "审计 accepted=false");
        check(lastAudit.format().contains("reason=notParked"), "审计原因 notParked");
        check(lastAudit.elapsedMs == 7L, "审计耗时透传");
    }

    private static void testConfirmStorageFailure() {
        FakeKeyValueStore store = new FakeKeyValueStore();
        Settings settings = new Settings(store);
        settings.setTpmsMac(TpmsPosition.FL, "AA:BB:CC:DD:EE:01");
        store.failNextCommit = true;
        TpmsImportPreview preview = TpmsImportPreview.from(
                TpmsConfigImporter.parse(MINIMAL_NEW_FL));
        TpmsPairingAudit audit = preview.confirm(settings, 0f, 3L);
        check(!audit.accepted, "提交失败应拒绝");
        check(TpmsConfigImporter.ERR_STORAGE.equals(audit.reasonCode), "原因 storage");
        check("AA:BB:CC:DD:EE:01".equals(settings.getTpmsMac(TpmsPosition.FL)),
                "失败回滚旧绑定");
        check(AppPrefs.SOURCE_NONE.equals(settings.getTpmsPairingSource()), "来源保持 none");
        check(settings.getTpmsConfigVersion() == 0, "版本保持 0");
        check(TpmsPairingAudit.summarize(audit.before)
                        .equals(TpmsPairingAudit.summarize(audit.after)),
                "失败前后绑定一致");
        check(audit.format().contains("reason=storage"), "审计原因 storage");
        check(audit.format().contains("accepted=false"), "审计 accepted=false");
    }

    private static void testConfirmNullSettings() {
        TpmsImportPreview preview = TpmsImportPreview.from(
                TpmsConfigImporter.parse(MINIMAL_NEW_FL));
        TpmsPairingAudit audit = preview.confirm(null, 0f, -5L);
        check(!audit.accepted, "null settings 应拒绝");
        check(TpmsConfigImporter.ERR_STORAGE.equals(audit.reasonCode), "原因 storage");
        check(audit.elapsedMs == 0L, "负耗时钳制为 0");
        check(TpmsPairingAudit.TEXT_NONE.equals(TpmsPairingAudit.summarize(audit.before)),
                "before 为空摘要");
        check(TpmsPairingAudit.TEXT_NONE.equals(TpmsPairingAudit.summarize(audit.after)),
                "after 为空摘要");
        check("FL=99:99:99:99:99:99".equals(TpmsPairingAudit.summarize(audit.target)),
                "target 仍有请求绑定");
        check(audit.format().contains("before=none target=FL=99:99:99:99:99:99 "
                + "accepted=false after=none elapsedMs=0 reason=storage"), "审计行完整");
    }

    private static void testAuditSummarizeAndOrder() {
        check(TpmsPairingAudit.TEXT_NONE.equals(TpmsPairingAudit.summarize(null)),
                "null 摘要 none");
        check(TpmsPairingAudit.TEXT_NONE.equals(
                TpmsPairingAudit.summarize(new HashMap<TpmsPosition, String>())),
                "空 map 摘要 none");
        Map<TpmsPosition, String> unordered = new HashMap<TpmsPosition, String>();
        unordered.put(TpmsPosition.RR, "AA:BB:CC:DD:EE:04");
        unordered.put(TpmsPosition.FL, "AA:BB:CC:DD:EE:01");
        unordered.put(TpmsPosition.FR, "AA:BB:CC:DD:EE:02");
        check("FL=AA:BB:CC:DD:EE:01,FR=AA:BB:CC:DD:EE:02,RR=AA:BB:CC:DD:EE:04"
                .equals(TpmsPairingAudit.summarize(unordered)), "摘要固定 FL/FR/RL/RR 顺序");
        Map<TpmsPosition, String> blanks = new HashMap<TpmsPosition, String>();
        blanks.put(TpmsPosition.FL, "");
        blanks.put(TpmsPosition.FR, null);
        check(TpmsPairingAudit.TEXT_NONE.equals(TpmsPairingAudit.summarize(blanks)),
                "空值与 null 跳过");
        TpmsPairingAudit audit = new TpmsPairingAudit(
                "manual", null, null, true, null, null, 100L);
        check(audit.before.isEmpty() && audit.target.isEmpty() && audit.after.isEmpty(),
                "null 绑定转为空 map");
        check(audit.elapsedMs == 100L, "耗时保留");
        check(("AUDIT_PAIR source=manual before=none target=none accepted=true after=none "
                + "elapsedMs=100 reason=none").equals(audit.format()), "完整审计行格式");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final String MINIMAL_NEW_FL = "{\"schema\":\"e03-tpms-config\",\"version\":1,"
            + "\"sensors\":[{\"position\":\"FL\",\"mac\":\"99:99:99:99:99:99\"}]}";

    private static final String FOUR_SENSORS_NEW = "{\"schema\":\"e03-tpms-config\",\"version\":1,"
            + "\"vehicle\":\"E03\",\"sensors\":["
            + "{\"position\":\"FL\",\"mac\":\"11:11:11:11:11:11\",\"name\":\"左前\"},"
            + "{\"position\":\"FR\",\"mac\":\"22:22:22:22:22:22\",\"name\":\"右前\"},"
            + "{\"position\":\"RL\",\"mac\":\"33:33:33:33:33:33\",\"name\":\"左后\"},"
            + "{\"position\":\"RR\",\"mac\":\"44:44:44:44:44:44\",\"name\":\"右后\"}]}";

    private static final String FOUR_SENSORS = "{\"schema\":\"e03-tpms-config\",\"version\":1,"
            + "\"vehicle\":\"E03\",\"sensors\":["
            + "{\"position\":\"FL\",\"mac\":\"AA:BB:CC:DD:EE:01\",\"name\":\"左前\"},"
            + "{\"position\":\"FR\",\"mac\":\"AA:BB:CC:DD:EE:02\",\"name\":\"右前\"},"
            + "{\"position\":\"RL\",\"mac\":\"AA:BB:CC:DD:EE:03\",\"name\":\"左后\"},"
            + "{\"position\":\"RR\",\"mac\":\"AA:BB:CC:DD:EE:04\",\"name\":\"右后\"}]}";
}
