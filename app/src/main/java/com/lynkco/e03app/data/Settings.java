package com.lynkco.e03app.data;

import com.lynkco.e03app.car.CarConstants;
import com.lynkco.e03app.car.DriveModeSettings;
import com.lynkco.e03app.tpms.TpmsMac;
import com.lynkco.e03app.tpms.TpmsPosition;
import com.lynkco.e03app.util.AppLog;

import java.util.EnumMap;
import java.util.Map;

/**
 * 用户设置纯逻辑层（M-10）：默认值、类型与范围回退、原子写入。
 * 通过 {@link KeyValueStore} 隔离 Android SharedPreferences，L2 可直接测试。
 */
public class Settings implements DriveModeSettings {
    public static final int TANK_CAPACITY_MIN_L = 40;
    public static final int TANK_CAPACITY_MAX_L = 80;

    private final KeyValueStore store;

    public Settings(KeyValueStore store) {
        if (store == null) {
            throw new IllegalArgumentException("store == null");
        }
        this.store = store;
    }

    // ---- 驾驶模式恢复 / ISS 守护（DriveModeSettings）----

    public boolean isRestoreLastDriveMode() {
        return readBoolean(AppPrefs.KEY_RESTORE_LAST_DRIVE_MODE,
                AppPrefs.DEFAULT_RESTORE_LAST_DRIVE_MODE);
    }

    public boolean setRestoreLastDriveMode(boolean enabled) {
        return commit(store.edit().putBoolean(AppPrefs.KEY_RESTORE_LAST_DRIVE_MODE, enabled));
    }

    /** 上次有效模式；缺失时回退旧 drive_target_mode 做一次性迁移，非法则默认舒适。 */
    public int getLastDriveMode() {
        String key = readContains(AppPrefs.KEY_LAST_DRIVE_MODE)
                ? AppPrefs.KEY_LAST_DRIVE_MODE : AppPrefs.KEY_DRIVE_TARGET_MODE;
        int mode = readInt(key, AppPrefs.DEFAULT_LAST_DRIVE_MODE);
        return isValidMode(mode) ? mode : AppPrefs.DEFAULT_LAST_DRIVE_MODE;
    }

    /** 非法模式忽略并返回 false，不覆盖旧值。 */
    public boolean setLastDriveMode(int mode) {
        if (!isValidMode(mode)) {
            AppLog.w(AppLog.TAG_CORE, "忽略非法上次模式: " + mode);
            return false;
        }
        return commit(store.edit().putInt(AppPrefs.KEY_LAST_DRIVE_MODE, mode));
    }

    public boolean isIssGuardEnabled() {
        return readBoolean(AppPrefs.KEY_ISS_GUARD_ENABLED, AppPrefs.DEFAULT_ISS_GUARD_ENABLED);
    }

    public boolean setIssGuardEnabled(boolean enabled) {
        return commit(store.edit().putBoolean(AppPrefs.KEY_ISS_GUARD_ENABLED, enabled));
    }

    @Override
    public boolean isRestoreEnabled() {
        return isRestoreLastDriveMode();
    }

    @Override
    public void setRestoreEnabled(boolean enabled) {
        setRestoreLastDriveMode(enabled);
    }

    @Override
    public int getLastMode() {
        return getLastDriveMode();
    }

    @Override
    public void setLastMode(int mode) {
        setLastDriveMode(mode);
    }

    // ---- 油箱容量 ----

    public int getTankCapacityL() {
        int value = readInt(AppPrefs.KEY_TANK_CAPACITY_L, AppPrefs.DEFAULT_TANK_CAPACITY_L);
        if (value < TANK_CAPACITY_MIN_L || value > TANK_CAPACITY_MAX_L) {
            return AppPrefs.DEFAULT_TANK_CAPACITY_L;
        }
        return value;
    }

    public boolean setTankCapacityL(int liters) {
        if (liters < TANK_CAPACITY_MIN_L || liters > TANK_CAPACITY_MAX_L) {
            AppLog.w(AppLog.TAG_CORE, "忽略非法油箱容量: " + liters);
            return false;
        }
        return commit(store.edit().putInt(AppPrefs.KEY_TANK_CAPACITY_L, liters));
    }

    /** 用户标定值是否优先于 ICarInfo 容量（默认 true）。 */
    public boolean isTankCapacityOverride() {
        return readBoolean(AppPrefs.KEY_TANK_CAPACITY_OVERRIDE,
                AppPrefs.DEFAULT_TANK_CAPACITY_OVERRIDE);
    }

    public boolean setTankCapacityOverride(boolean override) {
        return commit(store.edit().putBoolean(AppPrefs.KEY_TANK_CAPACITY_OVERRIDE, override));
    }

    // ---- 胎压单位与阈值 ----

    public String getTpmsUnit() {
        String unit = readString(AppPrefs.KEY_TPMS_UNIT, AppPrefs.DEFAULT_TPMS_UNIT);
        return isSupportedUnit(unit) ? unit : AppPrefs.DEFAULT_TPMS_UNIT;
    }

    public boolean setTpmsUnit(String unit) {
        if (!isSupportedUnit(unit)) {
            AppLog.w(AppLog.TAG_CORE, "忽略非法胎压单位: " + unit);
            return false;
        }
        return commit(store.edit().putString(AppPrefs.KEY_TPMS_UNIT, unit));
    }

    public float getTpmsLowThresholdBar() {
        float value = readFloat(AppPrefs.KEY_TPMS_LOW_THRESHOLD_BAR,
                AppPrefs.DEFAULT_TPMS_LOW_THRESHOLD_BAR);
        return isValidThreshold(value) ? value : AppPrefs.DEFAULT_TPMS_LOW_THRESHOLD_BAR;
    }

    public boolean setTpmsLowThresholdBar(float bar) {
        if (!isValidThreshold(bar)) {
            AppLog.w(AppLog.TAG_CORE, "忽略非法低压阈值: " + bar);
            return false;
        }
        return commit(store.edit().putFloat(AppPrefs.KEY_TPMS_LOW_THRESHOLD_BAR, bar));
    }

    public float getTpmsHighThresholdBar() {
        float value = readFloat(AppPrefs.KEY_TPMS_HIGH_THRESHOLD_BAR,
                AppPrefs.DEFAULT_TPMS_HIGH_THRESHOLD_BAR);
        return isValidThreshold(value) ? value : AppPrefs.DEFAULT_TPMS_HIGH_THRESHOLD_BAR;
    }

    public boolean setTpmsHighThresholdBar(float bar) {
        if (!isValidThreshold(bar)) {
            AppLog.w(AppLog.TAG_CORE, "忽略非法高压阈值: " + bar);
            return false;
        }
        return commit(store.edit().putFloat(AppPrefs.KEY_TPMS_HIGH_THRESHOLD_BAR, bar));
    }

    // ---- 四轮绑定 ----

    /** 未绑定或存储值非法时返回空字符串。 */
    public String getTpmsMac(TpmsPosition position) {
        if (position == null) {
            return "";
        }
        String normalized = TpmsMac.normalize(
                readString(macKey(position), ""));
        return normalized == null ? "" : normalized;
    }

    /** mac 为 null 或空字符串时清除绑定；非法 MAC 忽略并返回 false。 */
    public boolean setTpmsMac(TpmsPosition position, String mac) {
        if (position == null) {
            return false;
        }
        if (mac == null || mac.length() == 0) {
            return commit(store.edit().remove(macKey(position)));
        }
        String normalized = TpmsMac.normalize(mac);
        if (normalized == null) {
            AppLog.w(AppLog.TAG_TPMS, "忽略非法 MAC: " + mac);
            return false;
        }
        return commit(store.edit().putString(macKey(position), normalized));
    }

    /** 返回当前四轮绑定的快照（仅包含已绑定轮位）。 */
    public Map<TpmsPosition, String> getAllTpmsMacs() {
        Map<TpmsPosition, String> result = new EnumMap<TpmsPosition, String>(TpmsPosition.class);
        for (TpmsPosition position : TpmsPosition.values()) {
            String mac = getTpmsMac(position);
            if (mac.length() > 0) {
                result.put(position, mac);
            }
        }
        return result;
    }

    /**
     * 原子应用四轮绑定：一次 commit 写入指定轮位 MAC、配来源与配置版本；
     * 失败或异常时恢复写入前的旧值，未提供的轮位保持原绑定。
     */
    public boolean applyTpmsBindings(Map<TpmsPosition, String> bindings,
                                     String source, int configVersion) {
        if (bindings == null || source == null || configVersion < 0 || !isSupportedSource(source)) {
            return false;
        }
        Map<TpmsPosition, String> normalized = new EnumMap<TpmsPosition, String>(TpmsPosition.class);
        for (Map.Entry<TpmsPosition, String> entry : bindings.entrySet()) {
            if (entry.getKey() == null) {
                return false;
            }
            String mac = TpmsMac.normalize(entry.getValue());
            if (mac == null) {
                AppLog.w(AppLog.TAG_TPMS, "绑定应用拒绝：MAC 非法 " + entry.getValue());
                return false;
            }
            normalized.put(entry.getKey(), mac);
        }

        String[] keys = new String[normalized.size() + 2];
        String[] oldValues = new String[keys.length];
        boolean[] existed = new boolean[keys.length];
        int cursor = 0;
        for (Map.Entry<TpmsPosition, String> entry : normalized.entrySet()) {
            keys[cursor] = macKey(entry.getKey());
            cursor++;
        }
        keys[cursor] = AppPrefs.KEY_TPMS_PAIRING_SOURCE;
        cursor++;
        keys[cursor] = AppPrefs.KEY_TPMS_CONFIG_VERSION;
        for (int i = 0; i < keys.length; i++) {
            existed[i] = readContains(keys[i]);
            if (AppPrefs.KEY_TPMS_CONFIG_VERSION.equals(keys[i])) {
                oldValues[i] = existed[i]
                        ? String.valueOf(readInt(keys[i], AppPrefs.DEFAULT_TPMS_CONFIG_VERSION))
                        : null;
            } else {
                oldValues[i] = readString(keys[i], "");
            }
        }

        KeyValueStore.Editor editor = store.edit();
        for (Map.Entry<TpmsPosition, String> entry : normalized.entrySet()) {
            editor.putString(macKey(entry.getKey()), entry.getValue());
        }
        editor.putString(AppPrefs.KEY_TPMS_PAIRING_SOURCE, source);
        editor.putInt(AppPrefs.KEY_TPMS_CONFIG_VERSION, configVersion);

        boolean written = commit(editor);
        for (Map.Entry<TpmsPosition, String> entry : normalized.entrySet()) {
            AppLog.i(AppLog.TAG_TPMS, "绑定写入 " + entry.getKey().name() + "="
                    + entry.getValue() + " source=" + source + " ok=" + written);
        }
        if (written) {
            return true;
        }
        restore(keys, oldValues, existed);
        return false;
    }

    // ---- 配对来源 / 配置版本 ----

    public String getTpmsPairingSource() {
        String source = readString(AppPrefs.KEY_TPMS_PAIRING_SOURCE,
                AppPrefs.DEFAULT_TPMS_PAIRING_SOURCE);
        return isSupportedSource(source) ? source : AppPrefs.DEFAULT_TPMS_PAIRING_SOURCE;
    }

    public boolean setTpmsPairingSource(String source) {
        if (!isSupportedSource(source)) {
            AppLog.w(AppLog.TAG_TPMS, "忽略非法配对来源: " + source);
            return false;
        }
        return commit(store.edit().putString(AppPrefs.KEY_TPMS_PAIRING_SOURCE, source));
    }

    public int getTpmsConfigVersion() {
        int value = readInt(AppPrefs.KEY_TPMS_CONFIG_VERSION,
                AppPrefs.DEFAULT_TPMS_CONFIG_VERSION);
        return value < 0 ? AppPrefs.DEFAULT_TPMS_CONFIG_VERSION : value;
    }

    public boolean setTpmsConfigVersion(int version) {
        if (version < 0) {
            AppLog.w(AppLog.TAG_TPMS, "忽略非法配置版本: " + version);
            return false;
        }
        return commit(store.edit().putInt(AppPrefs.KEY_TPMS_CONFIG_VERSION, version));
    }

    // ---- 小工具缓存 JSON ----

    public String getWidgetStateJson() {
        return readString(AppPrefs.KEY_WIDGET_STATE_JSON, AppPrefs.DEFAULT_WIDGET_STATE_JSON);
    }

    public boolean setWidgetStateJson(String json) {
        String value = json == null ? "" : json;
        return commit(store.edit().putString(AppPrefs.KEY_WIDGET_STATE_JSON, value));
    }

    // ---- 配置版本 ----

    public int getPrefsVersion() {
        return readInt(AppPrefs.KEY_PREFS_VERSION, AppPrefs.PREFS_VERSION);
    }

    public boolean setPrefsVersion(int version) {
        if (version < 0) {
            return false;
        }
        return commit(store.edit().putInt(AppPrefs.KEY_PREFS_VERSION, version));
    }

    // ---- 内部工具 ----

    private void restore(String[] keys, String[] oldValues, boolean[] existed) {
        KeyValueStore.Editor editor = store.edit();
        for (int i = 0; i < keys.length; i++) {
            if (AppPrefs.KEY_TPMS_CONFIG_VERSION.equals(keys[i])) {
                if (existed[i]) {
                    try {
                        editor.putInt(keys[i], Integer.parseInt(oldValues[i]));
                    } catch (NumberFormatException e) {
                        editor.putInt(keys[i], AppPrefs.DEFAULT_TPMS_CONFIG_VERSION);
                    }
                } else {
                    editor.remove(keys[i]);
                }
            } else if (existed[i]) {
                editor.putString(keys[i], oldValues[i]);
            } else {
                editor.remove(keys[i]);
            }
        }
        if (!commit(editor)) {
            AppLog.e(AppLog.TAG_TPMS, "绑定回滚提交失败，原绑定可能未恢复");
        }
    }

    private boolean commit(KeyValueStore.Editor editor) {
        try {
            return editor.commit();
        } catch (RuntimeException e) {
            AppLog.e(AppLog.TAG_CORE, "设置写入异常", e);
            return false;
        }
    }

    private boolean readBoolean(String key, boolean defaultValue) {
        try {
            return store.getBoolean(key, defaultValue);
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_CORE, "读取设置失败 " + key + ": "
                    + e.getClass().getSimpleName());
            return defaultValue;
        }
    }

    private int readInt(String key, int defaultValue) {
        try {
            return store.getInt(key, defaultValue);
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_CORE, "读取设置失败 " + key + ": "
                    + e.getClass().getSimpleName());
            return defaultValue;
        }
    }

    private float readFloat(String key, float defaultValue) {
        try {
            return store.getFloat(key, defaultValue);
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_CORE, "读取设置失败 " + key + ": "
                    + e.getClass().getSimpleName());
            return defaultValue;
        }
    }

    private String readString(String key, String defaultValue) {
        try {
            String value = store.getString(key, defaultValue);
            return value == null ? defaultValue : value;
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_CORE, "读取设置失败 " + key + ": "
                    + e.getClass().getSimpleName());
            return defaultValue;
        }
    }

    private boolean readContains(String key) {
        try {
            return store.contains(key);
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_CORE, "读取设置失败 " + key + ": "
                    + e.getClass().getSimpleName());
            return false;
        }
    }

    private static String macKey(TpmsPosition position) {
        switch (position) {
            case FL:
                return AppPrefs.KEY_TPMS_MAC_FL;
            case FR:
                return AppPrefs.KEY_TPMS_MAC_FR;
            case RL:
                return AppPrefs.KEY_TPMS_MAC_RL;
            case RR:
                return AppPrefs.KEY_TPMS_MAC_RR;
            default:
                return AppPrefs.KEY_TPMS_MAC_FL;
        }
    }

    private static boolean isValidMode(int mode) {
        return mode == CarConstants.MODE_ECO || mode == CarConstants.MODE_COMFORT
                || mode == CarConstants.MODE_SPORT;
    }

    private static boolean isSupportedUnit(String unit) {
        return AppPrefs.UNIT_BAR.equals(unit) || AppPrefs.UNIT_PSI.equals(unit)
                || AppPrefs.UNIT_KPA.equals(unit);
    }

    private static boolean isSupportedSource(String source) {
        return AppPrefs.SOURCE_NONE.equals(source) || AppPrefs.SOURCE_QUICK.equals(source)
                || AppPrefs.SOURCE_MANUAL.equals(source);
    }

    private static boolean isValidThreshold(float bar) {
        return !Float.isNaN(bar) && !Float.isInfinite(bar) && bar > 0f;
    }
}
