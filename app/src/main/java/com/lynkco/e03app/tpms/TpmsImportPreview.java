package com.lynkco.e03app.tpms;

import com.lynkco.e03app.car.DriveModeGuard;
import com.lynkco.e03app.data.AppPrefs;
import com.lynkco.e03app.data.Settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * S2-4 快速配置预览与确认审计纯逻辑（SDD 5.7.6 / CONTRACTS 第 4 节）：
 * 解析结果 → 预览行与中文警告；用户确认后经 {@link TpmsConfigImporter#apply} 原子应用，
 * 产出 {@link TpmsPairingAudit} 供日志记录。不读文件、不碰 UI/BLE。
 */
public final class TpmsImportPreview {
    public static final String LABEL_FL = "左前";
    public static final String LABEL_FR = "右前";
    public static final String LABEL_RL = "左后";
    public static final String LABEL_RR = "右后";
    public static final String WARN_UNKNOWN_PROTOCOL_TEXT =
            "存在未知协议，已回退默认协议 ble_tpms_v1";
    public static final String WARN_VEHICLE_MISMATCH_TEXT =
            "配置车型与当前车辆（E03）不一致，请确认后应用";

    /** 预览单行：轮位标签、显示名称、归一化 MAC、实际生效协议与回退标记。 */
    public static final class Row {
        public final TpmsPosition position;
        public final String positionLabel;
        public final String displayName;
        public final String mac;
        public final String protocol;
        public final boolean protocolFallback;

        Row(TpmsPosition position, String positionLabel, String displayName, String mac,
            String protocol, boolean protocolFallback) {
            this.position = position;
            this.positionLabel = positionLabel;
            this.displayName = displayName;
            this.mac = mac;
            this.protocol = protocol;
            this.protocolFallback = protocolFallback;
        }
    }

    public final List<Row> rows;
    public final List<String> warnings;
    /** 校验通过的原始配置文本，仅用于保存诊断副本（不写日志）。 */
    public final String rawJson;

    private final TpmsConfigImporter.Result result;
    private final Map<TpmsPosition, String> targetBindings;

    private TpmsImportPreview(TpmsConfigImporter.Result result, List<Row> rows,
                              List<String> warnings, Map<TpmsPosition, String> targetBindings) {
        this.result = result;
        this.rows = Collections.unmodifiableList(rows);
        this.warnings = Collections.unmodifiableList(warnings);
        this.targetBindings = Collections.unmodifiableMap(targetBindings);
        this.rawJson = result.rawJson;
    }

    /** 校验失败的 Result 不可预览，返回 null；UI 直接展示 Result.reasonCode/message。 */
    public static TpmsImportPreview from(TpmsConfigImporter.Result result) {
        if (result == null || !result.ok) {
            return null;
        }
        List<Row> rows = new ArrayList<Row>(result.sensors.size());
        Map<TpmsPosition, String> bindings = new LinkedHashMap<TpmsPosition, String>();
        for (TpmsConfigImporter.Sensor sensor : result.sensors) {
            String label = positionLabel(sensor.position);
            String displayName = sensor.name != null && sensor.name.trim().length() > 0
                    ? sensor.name : label;
            rows.add(new Row(sensor.position, label, displayName, sensor.mac,
                    sensor.protocol, sensor.protocolFallback));
            bindings.put(sensor.position, sensor.mac);
        }
        List<String> warnings = new ArrayList<String>();
        for (String code : result.warnings) {
            String text = warningText(code);
            if (!warnings.contains(text)) {
                warnings.add(text);
            }
        }
        return new TpmsImportPreview(result, rows, warnings,
                new java.util.EnumMap<TpmsPosition, String>(bindings));
    }

    public static String positionLabel(TpmsPosition position) {
        if (position == null) {
            return "";
        }
        switch (position) {
            case FL:
                return LABEL_FL;
            case FR:
                return LABEL_FR;
            case RL:
                return LABEL_RL;
            case RR:
                return LABEL_RR;
            default:
                return "";
        }
    }

    public static String warningText(String code) {
        if (TpmsConfigImporter.WARN_UNKNOWN_PROTOCOL.equals(code)) {
            return WARN_UNKNOWN_PROTOCOL_TEXT;
        }
        if (TpmsConfigImporter.WARN_VEHICLE_MISMATCH.equals(code)) {
            return WARN_VEHICLE_MISMATCH_TEXT;
        }
        return "警告：" + code;
    }

    /**
     * 用户确认后应用：驻车门禁（车速 <1 km/h，不可读拒绝）+ 原子写入四轮绑定与来源/版本；
     * 失败不改旧绑定。无论成功失败都返回审计记录（accepted/reasonCode/after 可区分原因）。
     */
    public TpmsPairingAudit confirm(Settings settings, Float speedKph, long elapsedMs) {
        Map<TpmsPosition, String> before = settings == null
                ? new LinkedHashMap<TpmsPosition, String>() : settings.getAllTpmsMacs();
        boolean accepted = false;
        String reasonCode = null;
        if (settings == null) {
            reasonCode = TpmsConfigImporter.ERR_STORAGE;
        } else if (!DriveModeGuard.isParked(speedKph)) {
            reasonCode = TpmsConfigImporter.ERR_NOT_PARKED;
        } else {
            accepted = TpmsConfigImporter.apply(result, settings, speedKph);
            if (!accepted) {
                reasonCode = TpmsConfigImporter.ERR_STORAGE;
            }
        }
        Map<TpmsPosition, String> after = settings == null
                ? new LinkedHashMap<TpmsPosition, String>() : settings.getAllTpmsMacs();
        return new TpmsPairingAudit(AppPrefs.SOURCE_QUICK, before, targetBindings,
                accepted, after, reasonCode, elapsedMs);
    }

    @Override
    public String toString() {
        return "TpmsImportPreview rows=" + rows.size() + " warnings=" + warnings.size();
    }
}
