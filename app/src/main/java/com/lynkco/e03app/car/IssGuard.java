package com.lynkco.e03app.car;

/** 启停守护接口；前 3 个方法与 docs/CONTRACTS.md 第 6 节一致，isIntervening 见 SDD 6.2。 */
public interface IssGuard {
    void setEnabled(boolean enabled);

    void onDriveModeChanged(int mode);

    void onIssChanged(int iss);

    boolean isIntervening();
}
