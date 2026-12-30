package com.lynkco.e03app.data;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * S3-5 小工具展示态纯逻辑（SDD 5.9.2/5.9.3、CONTRACTS 第 5 节）。
 * 只做状态判定与状态行文案，不依赖 Android/RemoteViews。
 */
public final class WidgetStatusResolver {
    public enum State {
        REALTIME,
        STALE,
        PARKED_SLEEP,
        SERVICE_STOPPED,
        DISCONNECTED,
        NO_DATA
    }

    public static final long DRIVING_STALE_MS = 60000L;
    public static final long PARKED_SLEEP_MS = 300000L;
    public static final float DRIVING_SPEED_THRESHOLD_KPH = 1.0f;

    public static final String TEXT_REALTIME = "实时";
    public static final String TEXT_STALE_PREFIX = "已过期 ";
    public static final String TEXT_PARKED_SLEEP = "停车休眠";
    public static final String TEXT_SERVICE_STOPPED = "服务未运行";
    public static final String TEXT_DISCONNECTED = "未连接";
    public static final String TEXT_NO_DATA = "暂无数据";

    private WidgetStatusResolver() {
    }

    /**
     * 判定优先级：NO_DATA → SERVICE_STOPPED → DISCONNECTED → STALE（行驶 >60s）
     * → PARKED_SLEEP（驻车 >300s）→ REALTIME；时钟回拨视为新鲜；NaN 车速按驻车阈值。
     */
    public static State resolve(WidgetSnapshot snapshot, long nowMs) {
        if (snapshot == null || snapshot.updatedAtMs <= 0L) {
            return State.NO_DATA;
        }
        if (!snapshot.serviceAlive) {
            return State.SERVICE_STOPPED;
        }
        if (!snapshot.carConnected) {
            return State.DISCONNECTED;
        }
        if (nowMs < snapshot.updatedAtMs) {
            return State.REALTIME;
        }
        long age = nowMs - snapshot.updatedAtMs;
        boolean driving = !Float.isNaN(snapshot.speedKph)
                && !Float.isInfinite(snapshot.speedKph)
                && snapshot.speedKph > DRIVING_SPEED_THRESHOLD_KPH;
        if (driving) {
            return age > DRIVING_STALE_MS ? State.STALE : State.REALTIME;
        }
        return age > PARKED_SLEEP_MS ? State.PARKED_SLEEP : State.REALTIME;
    }

    /** 仅实时非灰显；过期/休眠/服务停止/未连接/无数据均需灰显。 */
    public static boolean isGrey(State state) {
        return state != State.REALTIME;
    }

    /** 状态行文案：实时 / 已过期 HH:mm / 停车休眠 / 服务未运行 / 未连接 / 暂无数据。 */
    public static String statusText(WidgetSnapshot snapshot, long nowMs) {
        State state = resolve(snapshot, nowMs);
        switch (state) {
            case REALTIME:
                return TEXT_REALTIME;
            case STALE:
                return TEXT_STALE_PREFIX + formatTime(snapshot.updatedAtMs);
            case PARKED_SLEEP:
                return TEXT_PARKED_SLEEP;
            case SERVICE_STOPPED:
                return TEXT_SERVICE_STOPPED;
            case DISCONNECTED:
                return TEXT_DISCONNECTED;
            case NO_DATA:
            default:
                return TEXT_NO_DATA;
        }
    }

    private static String formatTime(long updatedAtMs) {
        return new SimpleDateFormat("HH:mm", Locale.CHINA).format(new Date(updatedAtMs));
    }
}
