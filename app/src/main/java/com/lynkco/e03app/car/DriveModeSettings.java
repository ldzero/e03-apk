package com.lynkco.e03app.car;

/** 驾驶模式恢复的配置读写；Android 侧由 Settings/Prefs 实现，L2 用内存实现。 */
public interface DriveModeSettings {
    boolean isRestoreEnabled();

    void setRestoreEnabled(boolean enabled);

    int getLastMode();

    void setLastMode(int mode);
}
