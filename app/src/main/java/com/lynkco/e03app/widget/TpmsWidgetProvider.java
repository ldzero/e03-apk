package com.lynkco.e03app.widget;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.RemoteViews;

import com.lynkco.e03app.core.CoreService;
import com.lynkco.e03app.core.ServiceController;
import com.lynkco.e03app.data.Settings;
import com.lynkco.e03app.data.SharedPrefsStore;
import com.lynkco.e03app.data.WidgetSnapshot;
import com.lynkco.e03app.data.WidgetStateStore;
import com.lynkco.e03app.data.WidgetStateStoreImpl;
import com.lynkco.e03app.util.AppLog;
import com.lynkco.e03app.util.Clock;

/**
 * S3-3 小工具 Provider（SDD 5.9.3）：
 * onUpdate 只读缓存渲染，不启动服务、不做 BLE；onEnabled 尝试启动前台服务，失败仅记录；
 * 自定义 action REFRESH_WIDGET 仅重渲染缓存。
 */
public class TpmsWidgetProvider extends AppWidgetProvider {
    public static final String ACTION_REFRESH_WIDGET = "com.lynkco.e03app.action.REFRESH_WIDGET";

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        renderAll(context, appWidgetManager, appWidgetIds);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent != null && ACTION_REFRESH_WIDGET.equals(intent.getAction())) {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            int[] ids = manager.getAppWidgetIds(
                    new ComponentName(context, TpmsWidgetProvider.class));
            renderAll(context, manager, ids);
        }
    }

    /** 用户纵向调整高度（1×2 ↔ 1×1）后按新尺寸重渲染（只读缓存）。 */
    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager appWidgetManager,
                                          int appWidgetId, Bundle newOptions) {
        renderAll(context, appWidgetManager, new int[]{appWidgetId});
    }

    @Override
    public void onEnabled(Context context) {
        try {
            ServiceController.start(context);
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_WIDGET, "小工具 onEnabled 启动服务失败: "
                    + e.getClass().getSimpleName());
        }
    }

    private static void renderAll(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        if (manager == null || appWidgetIds == null || appWidgetIds.length == 0) {
            return;
        }
        try {
            WidgetStateStore store = new WidgetStateStoreImpl(
                    new SharedPrefsStore(context), Clock.SYSTEM);
            long now = Clock.SYSTEM.now();
            WidgetSnapshot snapshot = store.load();
            if (snapshot.serviceAlive && !CoreService.isRunning()) {
                // 重启/进程重建后缓存里的 serviceAlive 已过时：按真实状态展示“服务未运行”
                store.markServiceAlive(false, now);
                snapshot = store.load();
            }
            Settings settings = new Settings(new SharedPrefsStore(context));
            String unit = settings.getTpmsUnit();
            for (int appWidgetId : appWidgetIds) {
                boolean compact = WidgetRenderer.isCompact(context, appWidgetId);
                RemoteViews views = WidgetRenderer.build(context, snapshot, now, unit, compact);
                manager.updateAppWidget(appWidgetId, views);
            }
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_WIDGET, "小工具渲染失败: " + e.getClass().getSimpleName());
        }
    }
}
