package com.lynkco.e03app.widget;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * I-016 小工具双布局/声明静态一致性 L2 测试（纯 JVM）：
 * 保证 WidgetRenderer 绑定的 id 在 1×2 与 1×1 两套布局中完全一致，
 * 且布局仅使用 RemoteViews 支持的 View、tpms_widget_info.xml 满足双形态与纵向调高声明。
 */
public final class WidgetLayoutConsistencyTests {
    private static final String TALL_LAYOUT = "app/src/main/res/layout/widget_tpms_fuel.xml";
    private static final String COMPACT_LAYOUT =
            "app/src/main/res/layout/widget_tpms_fuel_compact.xml";
    private static final String WIDGET_INFO = "app/src/main/res/xml/tpms_widget_info.xml";

    private static final Set<String> REQUIRED_IDS = new LinkedHashSet<String>(Arrays.asList(
            "widget_root", "widget_title", "widget_time",
            "widget_fl_value", "widget_fr_value", "widget_rl_value", "widget_rr_value",
            "widget_fl_unit", "widget_fr_unit", "widget_rl_unit", "widget_rr_unit",
            "widget_fuel_percent", "widget_fuel_progress", "widget_fuel_range",
            "widget_status"
    ));
    private static final Set<String> ALLOWED_VIEWS = new HashSet<String>(Arrays.asList(
            "LinearLayout", "TextView", "ProgressBar", "ImageView"
    ));

    private static final Pattern ID_PATTERN =
            Pattern.compile("android:id=\"@\\+id/([a-zA-Z0-9_]+)\"");
    private static final Pattern TAG_PATTERN =
            Pattern.compile("<([a-zA-Z][a-zA-Z0-9_.]*)[\\s>/]");

    private WidgetLayoutConsistencyTests() {
    }

    public static void run() throws IOException {
        Set<String> tallIds = extractIds(read(TALL_LAYOUT));
        Set<String> compactIds = extractIds(read(COMPACT_LAYOUT));
        for (String id : REQUIRED_IDS) {
            check(tallIds.contains(id), "1x2 布局缺少 id: " + id);
            check(compactIds.contains(id), "1x1 紧凑布局缺少 id: " + id);
        }
        check(tallIds.equals(compactIds), "两套布局 id 集合必须完全一致");

        assertAllowedViews(TALL_LAYOUT, read(TALL_LAYOUT));
        assertAllowedViews(COMPACT_LAYOUT, read(COMPACT_LAYOUT));

        String info = read(WIDGET_INFO);
        check(info.contains("android:minWidth=\"120dp\""), "声明应保留 minWidth=120dp");
        check(info.contains("android:minHeight=\"160dp\""), "声明应保留 minHeight=160dp");
        check(info.contains("android:minResizeWidth=\"120dp\""), "声明应含 minResizeWidth=120dp");
        check(info.contains("android:minResizeHeight=\"80dp\""), "声明应含 minResizeHeight=80dp");
        check(info.contains("android:resizeMode=\"vertical\""), "声明应允许纵向调高");
        check(info.contains("android:widgetCategory=\"home_screen\""), "须使用标准 home_screen 分类");
        check(info.contains("android:updatePeriodMillis=\"0\""), "updatePeriodMillis 必须为 0");
        System.out.println("WidgetLayoutConsistencyTests: all checks passed");
    }

    private static void assertAllowedViews(String path, String xml) {
        Matcher matcher = TAG_PATTERN.matcher(xml);
        while (matcher.find()) {
            String tag = matcher.group(1);
            check(ALLOWED_VIEWS.contains(tag), path + " 含非 RemoteViews 支持控件: " + tag);
        }
    }

    private static Set<String> extractIds(String xml) {
        Set<String> ids = new LinkedHashSet<String>();
        Matcher matcher = ID_PATTERN.matcher(xml);
        while (matcher.find()) {
            ids.add(matcher.group(1));
        }
        return ids;
    }

    private static String read(String path) throws IOException {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
