package com.lynkco.e03app.tpms;

/** 轮胎轮位；索引与 SDD 5.8.1 的 TyreState.position 一致。 */
public enum TpmsPosition {
    FL(0),
    FR(1),
    RL(2),
    RR(3);

    private final int index;

    TpmsPosition(int index) {
        this.index = index;
    }

    public int index() {
        return index;
    }

    /** 严格匹配大写轮位名；不合法返回 null。 */
    public static TpmsPosition fromName(String name) {
        if (name == null) {
            return null;
        }
        for (TpmsPosition position : values()) {
            if (position.name().equals(name)) {
                return position;
            }
        }
        return null;
    }

    public static TpmsPosition fromIndex(int index) {
        for (TpmsPosition position : values()) {
            if (position.index == index) {
                return position;
            }
        }
        return null;
    }
}
