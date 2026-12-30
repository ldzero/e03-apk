package com.lynkco.e03app.data;

/**
 * I-016 小工具槽位尺寸判定纯逻辑（桌面 JVM 可测）：
 * 依据 AppWidgetOptions 的宽高（dp）选择 1×2 满高（3:4）或 1×1 半高（3:2）布局。
 * min 值优先、缺失取 max；无有效尺寸时默认满高；高度 < 宽度判为半高（3:2）。
 */
public final class WidgetSizeResolver {
    private WidgetSizeResolver() {
    }

    public static boolean isCompact(int minWidthDp, int minHeightDp,
                                    int maxWidthDp, int maxHeightDp) {
        int width = minWidthDp > 0 ? minWidthDp : maxWidthDp;
        int height = minHeightDp > 0 ? minHeightDp : maxHeightDp;
        if (width <= 0 || height <= 0) {
            return false;
        }
        return height < width;
    }
}
