package com.lynkco.e03app.data;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** S3-5 小工具展示态判定 L2 测试（纯 JVM）。 */
public final class WidgetStatusResolverTests {
    private static final long T0 = 1000000L;

    private WidgetStatusResolverTests() {
    }

    public static void run() {
        WidgetSnapshot parked = snapshot(T0, true, true, 0f);
        WidgetSnapshot driving = snapshot(T0, true, true, 40f);
        WidgetSnapshot empty = WidgetSnapshot.empty();

        // 无数据/空快照
        check(WidgetStatusResolver.resolve(empty, T0 + 1L) == WidgetStatusResolver.State.NO_DATA,
                "空快照应为无数据");
        check(WidgetStatusResolver.resolve(null, T0) == WidgetStatusResolver.State.NO_DATA,
                "null 快照应为无数据");

        // 服务停止/未连接优先级高于过期与无数据
        check(WidgetStatusResolver.resolve(snapshot(T0, true, false, 0f), T0 + 1L)
                        == WidgetStatusResolver.State.SERVICE_STOPPED,
                "服务停止优先");
        check(WidgetStatusResolver.resolve(snapshot(T0, false, true, 0f), T0 + 1L)
                        == WidgetStatusResolver.State.DISCONNECTED,
                "未连接判定");
        check(WidgetStatusResolver.resolve(snapshot(T0, false, false, 1f), T0 + 1L)
                        == WidgetStatusResolver.State.SERVICE_STOPPED,
                "服务停止优先于未连接");

        // 实时
        check(WidgetStatusResolver.resolve(parked, T0 + 120000L)
                        == WidgetStatusResolver.State.REALTIME,
                "驻车 120s 内实时");
        check(WidgetStatusResolver.resolve(driving, T0 + 60000L)
                        == WidgetStatusResolver.State.REALTIME,
                "行驶恰好 60s 仍实时");

        // 行驶过期 60s
        check(WidgetStatusResolver.resolve(driving, T0 + 60001L)
                        == WidgetStatusResolver.State.STALE,
                "行驶超过 60s 已过期");
        check(WidgetStatusResolver.resolve(driving, T0 + 300001L)
                        == WidgetStatusResolver.State.STALE,
                "行驶超过 300s 仍按已过期");

        // 驻车休眠 300s
        check(WidgetStatusResolver.resolve(parked, T0 + 300000L)
                        == WidgetStatusResolver.State.REALTIME,
                "驻车恰好 300s 仍实时");
        check(WidgetStatusResolver.resolve(parked, T0 + 300001L)
                        == WidgetStatusResolver.State.PARKED_SLEEP,
                "驻车超过 300s 停车休眠");

        // 车速边界：1.0 不算行驶；NaN 按驻车
        check(WidgetStatusResolver.resolve(snapshot(T0, true, true, 1.0f), T0 + 120000L)
                        == WidgetStatusResolver.State.REALTIME,
                "车速=1 不算行驶");
        check(WidgetStatusResolver.resolve(snapshot(T0, true, true, 1.0f), T0 + 300001L)
                        == WidgetStatusResolver.State.PARKED_SLEEP,
                "车速=1 按驻车阈值");
        check(WidgetStatusResolver.resolve(snapshot(T0, true, true, Float.NaN), T0 + 60001L)
                        == WidgetStatusResolver.State.REALTIME,
                "NaN 车速不按行驶过期");
        check(WidgetStatusResolver.resolve(snapshot(T0, true, true, Float.NaN), T0 + 300001L)
                        == WidgetStatusResolver.State.PARKED_SLEEP,
                "NaN 车速按驻车休眠");

        // 时钟回拨视为新鲜
        check(WidgetStatusResolver.resolve(driving, T0 - 1L)
                        == WidgetStatusResolver.State.REALTIME,
                "时钟回拨视为新鲜");

        // 灰显口径
        check(!WidgetStatusResolver.isGrey(WidgetStatusResolver.State.REALTIME), "实时不灰显");
        check(WidgetStatusResolver.isGrey(WidgetStatusResolver.State.STALE), "过期灰显");
        check(WidgetStatusResolver.isGrey(WidgetStatusResolver.State.PARKED_SLEEP), "休眠灰显");
        check(WidgetStatusResolver.isGrey(WidgetStatusResolver.State.SERVICE_STOPPED), "服务停止灰显");
        check(WidgetStatusResolver.isGrey(WidgetStatusResolver.State.DISCONNECTED), "未连接灰显");
        check(WidgetStatusResolver.isGrey(WidgetStatusResolver.State.NO_DATA), "无数据灰显");

        // 状态行文案
        check(WidgetStatusResolver.TEXT_REALTIME.equals(
                WidgetStatusResolver.statusText(parked, T0 + 1000L)), "实时文案");
        String expectedStale = "已过期 " + new SimpleDateFormat("HH:mm", Locale.CHINA)
                .format(new Date(T0));
        check(expectedStale.equals(WidgetStatusResolver.statusText(driving, T0 + 60001L)),
                "过期文案含 HH:mm");
        check(WidgetStatusResolver.TEXT_PARKED_SLEEP.equals(
                WidgetStatusResolver.statusText(parked, T0 + 300001L)), "停车休眠文案");
        check(WidgetStatusResolver.TEXT_SERVICE_STOPPED.equals(
                WidgetStatusResolver.statusText(snapshot(T0, true, false, 0f), T0 + 1L)),
                "服务未运行文案");
        check(WidgetStatusResolver.TEXT_DISCONNECTED.equals(
                WidgetStatusResolver.statusText(snapshot(T0, false, true, 0f), T0 + 1L)),
                "未连接文案");
        check(WidgetStatusResolver.TEXT_NO_DATA.equals(
                WidgetStatusResolver.statusText(empty, T0)), "无数据文案");
        System.out.println("WidgetStatusResolverTests: 28 assertions passed");
    }

    private static WidgetSnapshot snapshot(long updatedAtMs, boolean carConnected,
                                           boolean serviceAlive, float speedKph) {
        return new WidgetSnapshot(WidgetSnapshot.VERSION, updatedAtMs, carConnected,
                serviceAlive, speedKph, 22000, 50000, 431, null);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
