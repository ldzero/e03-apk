package com.lynkco.e03app.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.RemoteViews;

import com.lynkco.e03app.MainActivity;
import com.lynkco.e03app.R;
import com.lynkco.e03app.data.TyreState;
import com.lynkco.e03app.data.UnitConverter;
import com.lynkco.e03app.data.WidgetSizeResolver;
import com.lynkco.e03app.data.WidgetSnapshot;
import com.lynkco.e03app.data.WidgetStatusResolver;
import com.lynkco.e03app.util.AppLog;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * S3-3 小工具 RemoteViews 渲染（SDD 5.9.2/5.9.3）：
 * 只消费快照与纯逻辑（WidgetStatusResolver/UnitConverter），不启动服务、不做 BLE、不写缓存。
 */
public final class WidgetRenderer {
    private static final int[] TYRE_VIEW_IDS = {
            R.id.widget_fl_value,
            R.id.widget_fr_value,
            R.id.widget_rl_value,
            R.id.widget_rr_value
    };

    private static final int[] TYRE_UNIT_VIEW_IDS = {
            R.id.widget_fl_unit,
            R.id.widget_fr_unit,
            R.id.widget_rl_unit,
            R.id.widget_rr_unit
    };

    private WidgetRenderer() {
    }

    /**
     * 构建小工具视图：四轮压力（本地单位换算，无数据 `--`）、油量百分比/进度条/续航、
     * 状态行（实时/已过期 HH:mm/停车休眠/服务未运行/未连接/暂无数据）、时间与点击打开主界面。
     * 非实时状态全部灰显（文字 dim），实时状态压力/油量为 ink、状态行 accent。
     */
    public static RemoteViews build(Context context, WidgetSnapshot snapshot, long nowMs,
                                    String unit) {
        return build(context, snapshot, nowMs, unit, false);
    }

    /**
     * 按槽位尺寸选择布局：
     * compact=false → 1×2 满高（3:4，3 个竖向槽位）；
     * compact=true → 1×1 半高（3:2，6 个半高槽位）。
     */
    public static RemoteViews build(Context context, WidgetSnapshot snapshot, long nowMs,
                                    String unit, boolean compact) {
        WidgetSnapshot safe = snapshot == null ? WidgetSnapshot.empty() : snapshot;
        WidgetStatusResolver.State state = WidgetStatusResolver.resolve(safe, nowMs);
        boolean grey = WidgetStatusResolver.isGrey(state);
        int valueColor = context.getColor(grey ? R.color.dim : R.color.ink);
        int statusColor = context.getColor(
                state == WidgetStatusResolver.State.REALTIME ? R.color.accent : R.color.dim);

        int layoutId = compact ? R.layout.widget_tpms_fuel_compact : R.layout.widget_tpms_fuel;
        RemoteViews views = new RemoteViews(context.getPackageName(), layoutId);
        String time = new SimpleDateFormat("HH:mm", Locale.CHINA).format(new Date(nowMs));
        String pressureUnit = unit == null || unit.length() == 0 ? "bar" : unit;
        String unitText = unitLabel(context, pressureUnit);
        views.setTextViewText(R.id.widget_time,
                context.getString(R.string.widget_time_with_unit_format, unitText, time));
        for (int i = 0; i < WidgetSnapshot.TYRE_COUNT; i++) {
            TyreState tyre = safe.getTyre(i);
            views.setTextViewText(TYRE_VIEW_IDS[i],
                    UnitConverter.formatPressure(tyre.pressureKpa, pressureUnit));
            views.setTextColor(TYRE_VIEW_IDS[i], valueColor);
            views.setTextViewText(TYRE_UNIT_VIEW_IDS[i], unitText);
        }

        float fuelL = UnitConverter.mLToL(safe.fuelMl);
        float tankL = UnitConverter.mLToL(safe.tankMl);
        float percent = UnitConverter.computeFuelPercent(fuelL, tankL);
        boolean hasPercent = !Float.isNaN(percent);
        int percentInt = hasPercent ? Math.max(0, Math.min(100, Math.round(percent))) : 0;
        views.setTextViewText(R.id.widget_fuel_percent, hasPercent
                ? context.getString(R.string.widget_fuel_percent_format, percentInt)
                : context.getString(R.string.widget_fuel_percent_placeholder));
        views.setTextColor(R.id.widget_fuel_percent, valueColor);
        views.setProgressBar(R.id.widget_fuel_progress, 100, percentInt, false);

        String fuelText = !Float.isNaN(fuelL)
                ? context.getString(R.string.widget_fuel_liters_format, fuelL)
                : context.getString(R.string.widget_fuel_liters_placeholder);
        String rangeText = safe.rangeKm >= 0
                ? context.getString(R.string.widget_range_format, safe.rangeKm)
                : context.getString(R.string.widget_range_placeholder);
        views.setTextViewText(R.id.widget_fuel_range,
                context.getString(R.string.widget_fuel_detail_format, fuelText, rangeText));
        views.setTextColor(R.id.widget_fuel_range, valueColor);

        views.setTextViewText(R.id.widget_status, WidgetStatusResolver.statusText(safe, nowMs));
        views.setTextColor(R.id.widget_status, statusColor);
        views.setOnClickPendingIntent(R.id.widget_root, mainActivityIntent(context));
        return views;
    }

    /**
     * 根据 launcher 下发的 appWidgetOptions 判定当前槽位是否为 1×1 半高（3:2）：
     * 取 min 宽高（无则 max），高度小于宽度时判为半高；无 options 时默认按满高 1×2 渲染。
     */
    public static boolean isCompact(Context context, int appWidgetId) {
        try {
            Bundle options = AppWidgetManager.getInstance(context)
                    .getAppWidgetOptions(appWidgetId);
            if (options == null) {
                return false;
            }
            int minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
            int minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
            int maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0);
            int maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
            return WidgetSizeResolver.isCompact(minWidth, minHeight, maxWidth, maxHeight);
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_WIDGET, "读取小工具尺寸失败: " + e.getClass().getSimpleName());
            return false;
        }
    }

    private static String unitLabel(Context context, String unit) {
        if ("psi".equalsIgnoreCase(unit)) {
            return context.getString(R.string.unit_psi);
        }
        if ("kpa".equalsIgnoreCase(unit)) {
            return context.getString(R.string.unit_kpa);
        }
        return context.getString(R.string.unit_bar);
    }

    private static PendingIntent mainActivityIntent(Context context) {
        Intent intent = new Intent(context, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
