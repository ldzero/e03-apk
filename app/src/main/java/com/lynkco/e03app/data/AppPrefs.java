package com.lynkco.e03app.data;

import com.lynkco.e03app.car.CarConstants;

/** 存储键与默认值；键名与 docs/CONTRACTS.md 第 3 节、SRS 8.3 一致。 */
public final class AppPrefs {
    public static final String KEY_RESTORE_LAST_DRIVE_MODE = "restore_last_drive_mode";
    public static final String KEY_LAST_DRIVE_MODE = "last_drive_mode";
    /** 旧键：仅作 last_drive_mode 迁移兜底，不再写入新语义（ADR-0007）。 */
    public static final String KEY_DRIVE_MEMORY_ENABLED = "drive_memory_enabled";
    public static final String KEY_DRIVE_TARGET_MODE = "drive_target_mode";
    public static final String KEY_ISS_GUARD_ENABLED = "iss_guard_enabled";
    public static final String KEY_TANK_CAPACITY_L = "tank_capacity_l";
    public static final String KEY_TANK_CAPACITY_OVERRIDE = "tank_capacity_override";
    public static final String KEY_TPMS_UNIT = "tpms_unit";
    public static final String KEY_TPMS_LOW_THRESHOLD_BAR = "tpms_low_threshold_bar";
    public static final String KEY_TPMS_HIGH_THRESHOLD_BAR = "tpms_high_threshold_bar";
    public static final String KEY_TPMS_MAC_FL = "tpms_mac_fl";
    public static final String KEY_TPMS_MAC_FR = "tpms_mac_fr";
    public static final String KEY_TPMS_MAC_RL = "tpms_mac_rl";
    public static final String KEY_TPMS_MAC_RR = "tpms_mac_rr";
    public static final String KEY_TPMS_PAIRING_SOURCE = "tpms_pairing_source";
    public static final String KEY_TPMS_CONFIG_VERSION = "tpms_config_version";
    public static final String KEY_WIDGET_STATE_JSON = "widget_state_json";
    public static final String KEY_PREFS_VERSION = "prefs_version";

    public static final boolean DEFAULT_RESTORE_LAST_DRIVE_MODE = true;
    public static final int DEFAULT_LAST_DRIVE_MODE = CarConstants.MODE_COMFORT;
    public static final boolean DEFAULT_ISS_GUARD_ENABLED = false;
    public static final int DEFAULT_TANK_CAPACITY_L = 50;
    public static final boolean DEFAULT_TANK_CAPACITY_OVERRIDE = true;
    public static final String DEFAULT_TPMS_UNIT = "bar";
    public static final float DEFAULT_TPMS_LOW_THRESHOLD_BAR = 2.0f;
    public static final float DEFAULT_TPMS_HIGH_THRESHOLD_BAR = 3.2f;
    public static final String DEFAULT_TPMS_PAIRING_SOURCE = "none";
    public static final int DEFAULT_TPMS_CONFIG_VERSION = 0;
    public static final String DEFAULT_WIDGET_STATE_JSON = "";
    public static final int PREFS_VERSION = 1;

    public static final String UNIT_BAR = "bar";
    public static final String UNIT_PSI = "psi";
    public static final String UNIT_KPA = "kpa";

    public static final String SOURCE_NONE = "none";
    public static final String SOURCE_QUICK = "quick";
    public static final String SOURCE_MANUAL = "manual";

    private AppPrefs() {
    }
}
