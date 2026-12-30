package com.lynkco.e03app.car;

/** 驾驶模式记忆的配置读写；Android 侧由设置页/Prefs 实现，L2 用内存实现。 */
public interface DriveModeSettings {
    boolean isMemoryEnabled();

    void setMemoryEnabled(boolean enabled);

    int getTargetMode();

    void setTargetMode(int mode);
}
