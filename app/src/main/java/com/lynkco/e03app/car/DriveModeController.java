package com.lynkco.e03app.car;

/** 驾驶模式控制接口；签名与 docs/CONTRACTS.md 第 6 节一致。 */
public interface DriveModeController {
    int readMode();

    boolean requestApply(int mode);

    void evaluate(String trigger);

    void setMemoryEnabled(boolean enabled);

    void setTargetMode(int mode);
}
