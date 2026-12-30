package com.lynkco.e03app.tpms;

import com.lynkco.e03app.car.DriveModeGuard;
import com.lynkco.e03app.data.AppPrefs;
import com.lynkco.e03app.data.Settings;
import com.lynkco.e03app.util.AppLog;
import com.lynkco.e03app.util.Json;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * S2-4 快速配置导入纯逻辑：解析、校验与原子应用（SRS 8.5、CONTRACTS 第 4 节、SDD 5.7.6）。
 * 不读文件、不碰 UI/BLE；文件读取与预览由 TpmsPairingController 在真机侧完成。
 */
public final class TpmsConfigImporter {
    public static final int MAX_BYTES = 64 * 1024;
    public static final String SCHEMA = "e03-tpms-config";
    public static final int CONFIG_VERSION = 1;
    public static final String VEHICLE_ID = "E03";
    public static final String DEFAULT_PROTOCOL = "ble_tpms_v1";

    public static final String ERR_TOO_LARGE = "too_large";
    public static final String ERR_JSON = "json";
    public static final String ERR_SCHEMA = "schema";
    public static final String ERR_VERSION = "version";
    public static final String ERR_SENSORS = "sensors";
    public static final String ERR_POSITION = "position";
    public static final String ERR_DUPLICATE_POSITION = "duplicate_position";
    public static final String ERR_MAC = "mac";
    public static final String ERR_DUPLICATE_MAC = "duplicate_mac";
    public static final String ERR_NOT_PARKED = "notParked";
    public static final String ERR_STORAGE = "storage";

    public static final String WARN_UNKNOWN_PROTOCOL = "unknown_protocol";
    public static final String WARN_VEHICLE_MISMATCH = "vehicle_mismatch";

    private static final Set<String> KNOWN_PROTOCOLS = new HashSet<String>();

    static {
        KNOWN_PROTOCOLS.add(DEFAULT_PROTOCOL);
    }

    private TpmsConfigImporter() {
    }

    /** 单个传感器配置；protocol 为回退后的实际生效值。 */
    public static final class Sensor {
        public final TpmsPosition position;
        public final String mac;
        public final String name;
        public final String protocol;
        public final boolean protocolFallback;

        Sensor(TpmsPosition position, String mac, String name, String protocol,
               boolean protocolFallback) {
            this.position = position;
            this.mac = mac;
            this.name = name;
            this.protocol = protocol;
            this.protocolFallback = protocolFallback;
        }
    }

    /** 解析/校验结果；ok=false 时 reasonCode/message 给出具体原因。 */
    public static final class Result {
        public final boolean ok;
        public final String reasonCode;
        public final String message;
        public final List<Sensor> sensors;
        public final List<String> warnings;
        public final String rawJson;
        public final int configVersion;

        Result(boolean ok, String reasonCode, String message, List<Sensor> sensors,
               List<String> warnings, String rawJson, int configVersion) {
            this.ok = ok;
            this.reasonCode = reasonCode;
            this.message = message;
            this.sensors = Collections.unmodifiableList(sensors);
            this.warnings = Collections.unmodifiableList(warnings);
            this.rawJson = rawJson;
            this.configVersion = configVersion;
        }

        public boolean hasWarning(String code) {
            return warnings.contains(code);
        }
    }

    public static Result parse(String json) {
        if (json == null) {
            return reject(ERR_JSON, "配置内容为空");
        }
        return parse(json.getBytes(StandardCharsets.UTF_8));
    }

    public static Result parse(byte[] data) {
        if (data == null) {
            return reject(ERR_JSON, "配置内容为空");
        }
        if (data.length > MAX_BYTES) {
            return reject(ERR_TOO_LARGE, "配置文件超过 64KB 上限");
        }
        String text;
        try {
            text = decodeUtf8(data);
        } catch (CharacterCodingException e) {
            return reject(ERR_JSON, "配置文件不是合法 UTF-8");
        }
        if (text.length() > 0 && text.charAt(0) == '\uFEFF') {
            text = text.substring(1);
        }
        Object parsed;
        try {
            parsed = Json.parse(text);
        } catch (Json.ParseException e) {
            return reject(ERR_JSON, "JSON 解析失败: " + e.getMessage());
        }
        if (!(parsed instanceof Map)) {
            return reject(ERR_JSON, "配置根节点必须是 JSON 对象");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> root = (Map<String, Object>) parsed;

        Object schemaValue = root.get("schema");
        if (!(schemaValue instanceof String) || !SCHEMA.equals(schemaValue)) {
            return reject(ERR_SCHEMA, "schema 必须为 " + SCHEMA);
        }
        Integer version = intValue(root.get("version"));
        if (version == null || version.intValue() != CONFIG_VERSION) {
            return reject(ERR_VERSION, "不支持的配置版本: " + root.get("version"));
        }
        Object sensorsValue = root.get("sensors");
        if (!(sensorsValue instanceof List)) {
            return reject(ERR_SENSORS, "sensors 必须为数组");
        }
        List<?> rawSensors = (List<?>) sensorsValue;
        if (rawSensors.size() < 1 || rawSensors.size() > 4) {
            return reject(ERR_SENSORS, "sensors 必须包含 1~4 项");
        }

        List<String> warnings = new ArrayList<String>();
        Object vehicleValue = root.get("vehicle");
        if (vehicleValue instanceof String && ((String) vehicleValue).length() > 0
                && !VEHICLE_ID.equalsIgnoreCase((String) vehicleValue)) {
            warnings.add(WARN_VEHICLE_MISMATCH);
        }

        List<Sensor> sensors = new ArrayList<Sensor>(rawSensors.size());
        Set<TpmsPosition> seenPositions = new HashSet<TpmsPosition>();
        Set<String> seenMacs = new HashSet<String>();
        for (int i = 0; i < rawSensors.size(); i++) {
            Object item = rawSensors.get(i);
            if (!(item instanceof Map)) {
                return reject(ERR_SENSORS, "sensors[" + i + "] 不是对象");
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> entry = (Map<String, Object>) item;

            Object positionValue = entry.get("position");
            TpmsPosition position = positionValue instanceof String
                    ? TpmsPosition.fromName((String) positionValue) : null;
            if (position == null) {
                return reject(ERR_POSITION, "轮位非法: " + positionValue);
            }
            if (!seenPositions.add(position)) {
                return reject(ERR_DUPLICATE_POSITION, "轮位重复: " + position.name());
            }

            Object macValue = entry.get("mac");
            String mac = macValue instanceof String ? TpmsMac.normalize((String) macValue) : null;
            if (mac == null) {
                return reject(ERR_MAC, "MAC 格式非法: " + macValue);
            }
            if (!seenMacs.add(mac)) {
                return reject(ERR_DUPLICATE_MAC, "MAC 重复: " + mac);
            }

            Object nameValue = entry.get("name");
            String name = nameValue instanceof String ? (String) nameValue : "";

            Object protocolValue = entry.get("protocol");
            String protocol = DEFAULT_PROTOCOL;
            boolean protocolFallback = false;
            if (protocolValue instanceof String && ((String) protocolValue).length() > 0) {
                String rawProtocol = (String) protocolValue;
                if (KNOWN_PROTOCOLS.contains(rawProtocol)) {
                    protocol = rawProtocol;
                } else {
                    protocolFallback = true;
                    if (!warnings.contains(WARN_UNKNOWN_PROTOCOL)) {
                        warnings.add(WARN_UNKNOWN_PROTOCOL);
                    }
                    AppLog.w(AppLog.TAG_TPMS, "未知协议 profile: " + rawProtocol
                            + "，回退默认 " + DEFAULT_PROTOCOL);
                }
            }
            sensors.add(new Sensor(position, mac, name, protocol, protocolFallback));
        }
        return new Result(true, null, null, sensors, warnings, text, CONFIG_VERSION);
    }

    /**
     * 原子应用：仅允许驻车（车速 <1 km/h）；写前备份旧绑定，提交失败由 Settings 回滚。
     */
    public static boolean apply(Result result, Settings settings, Float speedKph) {
        if (result == null || !result.ok || settings == null) {
            return false;
        }
        if (!DriveModeGuard.isParked(speedKph)) {
            AppLog.w(AppLog.TAG_TPMS, "配置应用放弃: " + ERR_NOT_PARKED
                    + " speed=" + speedKph);
            return false;
        }
        Map<TpmsPosition, String> bindings = new LinkedHashMap<TpmsPosition, String>();
        for (Sensor sensor : result.sensors) {
            bindings.put(sensor.position, sensor.mac);
        }
        boolean applied = settings.applyTpmsBindings(bindings, AppPrefs.SOURCE_QUICK,
                result.configVersion);
        AppLog.i(AppLog.TAG_TPMS, "配置应用" + (applied ? "成功" : "失败")
                + " count=" + bindings.size());
        return applied;
    }

    private static Result reject(String code, String message) {
        return new Result(false, code, message, new ArrayList<Sensor>(),
                new ArrayList<String>(), null, 0);
    }

    private static String decodeUtf8(byte[] data) throws CharacterCodingException {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        return decoder.decode(ByteBuffer.wrap(data)).toString();
    }

    private static Integer intValue(Object value) {
        if (!(value instanceof Number)) {
            return null;
        }
        Number number = (Number) value;
        if (number instanceof Long) {
            long l = number.longValue();
            if (l < Integer.MIN_VALUE || l > Integer.MAX_VALUE) {
                return null;
            }
            return Integer.valueOf((int) l);
        }
        double d = number.doubleValue();
        if (Double.isNaN(d) || Double.isInfinite(d) || d != Math.rint(d)) {
            return null;
        }
        if (d < Integer.MIN_VALUE || d > Integer.MAX_VALUE) {
            return null;
        }
        return Integer.valueOf((int) d);
    }
}
