package com.lynkco.e03app.data;

import com.lynkco.e03app.util.AppLog;
import com.lynkco.e03app.util.Clock;
import com.lynkco.e03app.util.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * S3-1 小工具缓存纯逻辑实现：读写 widget_state_json（CONTRACTS 第 5 节）。
 * 读取失败/版本不符回退空快照并记录；写入单键批量提交，失败只记录不崩溃。
 */
public class WidgetStateStoreImpl implements WidgetStateStore {
    private final KeyValueStore store;
    private final Clock clock;

    public WidgetStateStoreImpl(KeyValueStore store, Clock clock) {
        if (store == null) {
            throw new IllegalArgumentException("store == null");
        }
        if (clock == null) {
            throw new IllegalArgumentException("clock == null");
        }
        this.store = store;
        this.clock = clock;
    }

    @Override
    public synchronized void updateVehicle(VehicleSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        WidgetSnapshot current = load();
        long updatedAt = snapshot.updatedAtMs > 0L
                ? snapshot.updatedAtMs : current.updatedAtMs;
        WidgetSnapshot next = new WidgetSnapshot(WidgetSnapshot.VERSION, updatedAt,
                snapshot.carConnected, current.serviceAlive, snapshot.speedKph,
                litersToMl(snapshot.fuelL), litersToMl(snapshot.tankCapacityL),
                snapshot.rangeKm, current.tyres);
        persist(next);
    }

    @Override
    public synchronized void updateTyres(TyreState[] tyres) {
        if (tyres == null) {
            return;
        }
        WidgetSnapshot current = load();
        TyreState[] merged = new TyreState[WidgetSnapshot.TYRE_COUNT];
        for (int i = 0; i < WidgetSnapshot.TYRE_COUNT; i++) {
            merged[i] = current.tyres[i];
        }
        for (TyreState tyre : tyres) {
            if (tyre != null && tyre.position >= 0 && tyre.position < WidgetSnapshot.TYRE_COUNT) {
                merged[tyre.position] = tyre;
            }
        }
        WidgetSnapshot next = new WidgetSnapshot(WidgetSnapshot.VERSION, clock.now(),
                current.carConnected, current.serviceAlive, current.speedKph,
                current.fuelMl, current.tankMl, current.rangeKm, merged);
        persist(next);
    }

    @Override
    public synchronized void markServiceAlive(boolean alive, long now) {
        WidgetSnapshot current = load();
        WidgetSnapshot next = new WidgetSnapshot(WidgetSnapshot.VERSION, current.updatedAtMs,
                current.carConnected, alive, current.speedKph, current.fuelMl,
                current.tankMl, current.rangeKm, current.tyres);
        persist(next);
    }

    @Override
    public synchronized WidgetSnapshot load() {
        String json = readStateJson();
        if (json.length() == 0) {
            return WidgetSnapshot.empty();
        }
        try {
            return decode(json);
        } catch (Json.ParseException e) {
            AppLog.w(AppLog.TAG_WIDGET, "小工具缓存解析失败，回退空快照: " + e.getMessage());
            return WidgetSnapshot.empty();
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_WIDGET, "小工具缓存读取异常: "
                    + e.getClass().getSimpleName());
            return WidgetSnapshot.empty();
        }
    }

    private String readStateJson() {
        try {
            String value = store.getString(AppPrefs.KEY_WIDGET_STATE_JSON,
                    AppPrefs.DEFAULT_WIDGET_STATE_JSON);
            return value == null ? "" : value;
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_WIDGET, "小工具缓存读取异常: "
                    + e.getClass().getSimpleName());
            return "";
        }
    }

    private void persist(WidgetSnapshot snapshot) {
        String json;
        try {
            json = encode(snapshot);
        } catch (RuntimeException e) {
            AppLog.e(AppLog.TAG_WIDGET, "小工具缓存编码失败", e);
            return;
        }
        boolean ok = false;
        try {
            ok = store.edit()
                    .putString(AppPrefs.KEY_WIDGET_STATE_JSON, json)
                    .commit();
        } catch (RuntimeException e) {
            AppLog.e(AppLog.TAG_WIDGET, "小工具缓存写入异常", e);
        }
        if (!ok) {
            AppLog.w(AppLog.TAG_WIDGET, "小工具缓存写入失败");
        }
    }

    static String encode(WidgetSnapshot snapshot) {
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("v", Integer.valueOf(WidgetSnapshot.VERSION));
        root.put("updatedAt", Long.valueOf(snapshot.updatedAtMs));
        root.put("carConnected", Boolean.valueOf(snapshot.carConnected));
        root.put("serviceAlive", Boolean.valueOf(snapshot.serviceAlive));
        root.put("speedKph", Float.isNaN(snapshot.speedKph) || Float.isInfinite(snapshot.speedKph)
                ? null : Float.valueOf(snapshot.speedKph));
        root.put("fuelMl", Integer.valueOf(snapshot.fuelMl));
        root.put("tankMl", Integer.valueOf(snapshot.tankMl));
        root.put("rangeKm", Integer.valueOf(snapshot.rangeKm));
        List<Object> tyres = new ArrayList<Object>();
        for (TyreState tyre : snapshot.tyres) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("p", Integer.valueOf(tyre.position));
            item.put("mac", tyre.mac);
            item.put("kpa", Integer.valueOf(tyre.pressureKpa));
            item.put("c", Integer.valueOf(tyre.temperatureC));
            item.put("b", Integer.valueOf(tyre.batteryPct));
            item.put("alarm", Integer.valueOf(tyre.alarm));
            item.put("seen", Long.valueOf(tyre.lastSeenAt));
            tyres.add(item);
        }
        root.put("tyres", tyres);
        return Json.stringify(root);
    }

    static WidgetSnapshot decode(String json) throws Json.ParseException {
        Object parsed = Json.parse(json);
        if (!(parsed instanceof Map)) {
            AppLog.w(AppLog.TAG_WIDGET, "小工具缓存根节点不是对象，回退空快照");
            return WidgetSnapshot.empty();
        }
        Map<?, ?> root = (Map<?, ?>) parsed;
        Integer version = parseInteger(root.get("v"));
        if (version == null || version.intValue() != WidgetSnapshot.VERSION) {
            AppLog.w(AppLog.TAG_WIDGET, "小工具缓存版本不匹配，回退空快照");
            return WidgetSnapshot.empty();
        }
        long updatedAt = longValue(root.get("updatedAt"), 0L);
        boolean carConnected = booleanValue(root.get("carConnected"), false);
        boolean serviceAlive = booleanValue(root.get("serviceAlive"), false);
        float speedKph = floatValue(root.get("speedKph"), Float.NaN);
        int fuelMl = intValue(root.get("fuelMl"), -1);
        int tankMl = intValue(root.get("tankMl"), -1);
        int rangeKm = intValue(root.get("rangeKm"), -1);

        TyreState[] tyres = new TyreState[WidgetSnapshot.TYRE_COUNT];
        for (int i = 0; i < WidgetSnapshot.TYRE_COUNT; i++) {
            tyres[i] = TyreState.unknown(i);
        }
        Object tyresValue = root.get("tyres");
        if (tyresValue instanceof List) {
            for (Object item : (List<?>) tyresValue) {
                if (!(item instanceof Map)) {
                    continue;
                }
                Map<?, ?> entry = (Map<?, ?>) item;
                int position = intValue(entry.get("p"), -1);
                if (position < 0 || position >= WidgetSnapshot.TYRE_COUNT) {
                    continue;
                }
                String mac = entry.get("mac") instanceof String ? (String) entry.get("mac") : "";
                int pressure = intValue(entry.get("kpa"), TyreState.PRESSURE_UNKNOWN);
                int temperature = intValue(entry.get("c"), TyreState.TEMPERATURE_UNKNOWN);
                int battery = intValue(entry.get("b"), TyreState.BATTERY_UNKNOWN);
                int alarm = intValue(entry.get("alarm"), TyreState.ALARM_NONE);
                long seen = longValue(entry.get("seen"), 0L);
                tyres[position] = new TyreState(position, mac, pressure, temperature,
                        battery, alarm, 0, seen);
            }
        }
        return new WidgetSnapshot(WidgetSnapshot.VERSION, updatedAt, carConnected, serviceAlive,
                speedKph, fuelMl, tankMl, rangeKm, tyres);
    }

    private static int litersToMl(float liters) {
        if (Float.isNaN(liters) || Float.isInfinite(liters) || liters < 0f) {
            return -1;
        }
        return Math.round(liters * 1000.0f);
    }

    private static int intValue(Object value, int defaultValue) {
        Integer parsed = parseInteger(value);
        return parsed == null ? defaultValue : parsed.intValue();
    }

    private static Integer parseInteger(Object value) {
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

    private static long longValue(Object value, long defaultValue) {
        if (!(value instanceof Number)) {
            return defaultValue;
        }
        Number number = (Number) value;
        if (number instanceof Long) {
            return number.longValue();
        }
        double d = number.doubleValue();
        if (Double.isNaN(d) || Double.isInfinite(d) || d != Math.rint(d)) {
            return defaultValue;
        }
        return (long) d;
    }

    private static float floatValue(Object value, float defaultValue) {
        if (!(value instanceof Number)) {
            return defaultValue;
        }
        float f = ((Number) value).floatValue();
        if (Float.isNaN(f) || Float.isInfinite(f)) {
            return defaultValue;
        }
        return f;
    }

    private static boolean booleanValue(Object value, boolean defaultValue) {
        return value instanceof Boolean ? ((Boolean) value).booleanValue() : defaultValue;
    }
}
