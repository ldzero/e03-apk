package com.lynkco.e03app.data;

/** S1-6 数据新鲜度判断 L2 测试（纯 JVM）。 */
public final class FreshnessTests {
    private FreshnessTests() {
    }

    public static void run() {
        check(Freshness.isStale(0L, 1000L), "无数据应视为过期");
        check(!Freshness.hasData(0L), "时间戳 0 应无数据");
        check(!Freshness.isStale(1000000L, 1000000L), "0s 应新鲜");
        check(!Freshness.isStale(1000000L, 1120000L), "恰好 120s 应仍新鲜");
        check(Freshness.isStale(1000000L, 1120001L), "超过 120s 应过期");
        check(!Freshness.isStale(1000000L, 900000L), "时钟回拨应视为新鲜");
        check(Freshness.isStale(1000000L, 1060001L, 60000L), "60s 阈值应以参数为准");
        check(Freshness.ageMs(1000000L, 1030000L) == 30000L, "age 计算");
        check(Freshness.ageMs(0L, 1030000L) == -1L, "无数据 age 为 -1");
        System.out.println("FreshnessTests: 9 assertions passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
