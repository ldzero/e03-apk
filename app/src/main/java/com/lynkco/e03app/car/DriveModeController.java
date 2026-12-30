package com.lynkco.e03app.car;

/** 驾驶模式控制接口；签名与 docs/CONTRACTS.md 第 6 节一致。 */
public interface DriveModeController {
    int readMode();

    boolean requestApply(int mode);

    void onStartup(boolean powerOnCycle);

    void evaluate(String trigger);

    void onStartupWindowEnd();

    void onModeObserved(int mode);

    void setRestoreEnabled(boolean enabled);

    boolean isStartupPending();
}
