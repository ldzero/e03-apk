package com.lynkco.e03app.tpms;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * S2-4 配对审计模型（纯逻辑）：记录来源、四轮绑定 before/target/accepted/after、耗时与原因。
 * 审计行只含轮位与 MAC，不记录配置文件全文（SDD 5.7.6）。
 */
public final class TpmsPairingAudit {
    public static final String TEXT_NONE = "none";

    public final String source;
    public final Map<TpmsPosition, String> before;
    public final Map<TpmsPosition, String> target;
    public final boolean accepted;
    public final Map<TpmsPosition, String> after;
    public final String reasonCode;
    public final long elapsedMs;

    public TpmsPairingAudit(String source, Map<TpmsPosition, String> before,
                            Map<TpmsPosition, String> target, boolean accepted,
                            Map<TpmsPosition, String> after, String reasonCode, long elapsedMs) {
        this.source = source == null ? "" : source;
        this.before = orderedCopy(before);
        this.target = orderedCopy(target);
        this.accepted = accepted;
        this.after = orderedCopy(after);
        this.reasonCode = reasonCode;
        this.elapsedMs = elapsedMs < 0L ? 0L : elapsedMs;
    }

    /** 固定顺序 FL/FR/RL/RR 输出绑定摘要，如 "FL=AA:BB:CC:DD:EE:01,RL=AA:BB:CC:DD:EE:03"；空为 "none"。 */
    public static String summarize(Map<TpmsPosition, String> bindings) {
        if (bindings == null || bindings.isEmpty()) {
            return TEXT_NONE;
        }
        StringBuilder builder = new StringBuilder();
        for (TpmsPosition position : TpmsPosition.values()) {
            String mac = bindings.get(position);
            if (mac == null || mac.length() == 0) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append(position.name()).append('=').append(mac);
        }
        return builder.length() == 0 ? TEXT_NONE : builder.toString();
    }

    /** 复制一份并替换耗时（用于外部计时后补齐审计耗时）。 */
    public TpmsPairingAudit withElapsedMs(long elapsedMs) {
        return new TpmsPairingAudit(source, before, target, accepted, after, reasonCode, elapsedMs);
    }

    /** 单行审计日志：AUDIT_PAIR source=... before=... target=... accepted=... after=... elapsedMs=... reason=... */
    public String format() {
        return "AUDIT_PAIR source=" + source
                + " before=" + summarize(before)
                + " target=" + summarize(target)
                + " accepted=" + accepted
                + " after=" + summarize(after)
                + " elapsedMs=" + elapsedMs
                + " reason=" + (reasonCode == null ? TEXT_NONE : reasonCode);
    }

    private static Map<TpmsPosition, String> orderedCopy(Map<TpmsPosition, String> bindings) {
        Map<TpmsPosition, String> copy = new EnumMap<TpmsPosition, String>(TpmsPosition.class);
        if (bindings != null) {
            for (TpmsPosition position : TpmsPosition.values()) {
                String mac = bindings.get(position);
                if (mac != null && mac.length() > 0) {
                    copy.put(position, mac);
                }
            }
        }
        return Collections.unmodifiableMap(copy);
    }
}
