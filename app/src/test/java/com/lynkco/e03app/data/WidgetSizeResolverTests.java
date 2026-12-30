package com.lynkco.e03app.data;

/** I-016 小工具槽位尺寸判定 L2 测试（纯 JVM）。 */
public final class WidgetSizeResolverTests {
    private WidgetSizeResolverTests() {
    }

    public static void run() {
        // 1×2 满高（3:4，约 405×519dp）→ 非紧凑
        check(!WidgetSizeResolver.isCompact(405, 519, 0, 0), "1x2 满高 min");
        check(!WidgetSizeResolver.isCompact(120, 160, 0, 0), "1x2 基准 120x160");
        // 1×1 半高（3:2，约 405×250dp）→ 紧凑
        check(WidgetSizeResolver.isCompact(405, 250, 0, 0), "1x1 半高 min");
        check(WidgetSizeResolver.isCompact(120, 80, 0, 0), "1x1 基准 120x80");
        // min 缺失时回退 max
        check(WidgetSizeResolver.isCompact(0, 0, 405, 250), "仅 max 半高");
        check(!WidgetSizeResolver.isCompact(0, 0, 405, 520), "仅 max 满高");
        // min 部分缺失时逐维度回退
        check(WidgetSizeResolver.isCompact(0, 250, 405, 0), "min 部分缺失半高");
        check(!WidgetSizeResolver.isCompact(405, 0, 0, 519), "min 部分缺失满高");
        // 方形/边界：高==宽按满高，不小于
        check(!WidgetSizeResolver.isCompact(200, 200, 0, 0), "高度等于宽度不判半高");
        // 无有效尺寸/非法 → 默认满高
        check(!WidgetSizeResolver.isCompact(0, 0, 0, 0), "无 options 默认满高");
        check(!WidgetSizeResolver.isCompact(-1, -1, -1, -1), "非法尺寸默认满高");
        check(!WidgetSizeResolver.isCompact(0, 250, 0, 0), "宽缺失默认满高");
        System.out.println("WidgetSizeResolverTests: 12 assertions passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
