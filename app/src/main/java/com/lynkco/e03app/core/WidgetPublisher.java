package com.lynkco.e03app.core;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.RemoteViews;

import com.lynkco.e03app.car.FuelReader;
import com.lynkco.e03app.data.Settings;
import com.lynkco.e03app.data.SharedPrefsStore;
import com.lynkco.e03app.data.TyreState;
import com.lynkco.e03app.data.VehicleSnapshot;
import com.lynkco.e03app.data.WidgetPublishPolicy;
import com.lynkco.e03app.data.WidgetSnapshot;
import com.lynkco.e03app.data.WidgetStateStore;
import com.lynkco.e03app.data.WidgetStateStoreImpl;
import com.lynkco.e03app.util.AppLog;
import com.lynkco.e03app.util.Clock;
import com.lynkco.e03app.widget.TpmsWidgetProvider;
import com.lynkco.e03app.widget.WidgetRenderer;

/**
 * S3-4 小工具推送器（SDD 5.9.3）：
 * 数据变化 → 写 WidgetStateStore → 按 WidgetPublishPolicy 节流（胎压 1000ms；油量变化 >0.5L 立即，
 * 否则 30s）→ 主线程读取最新快照 → 渲染并更新所有 AppWidget 实例。
 * 服务启停、连接变化、油量由未知变为已知时立即推送并同步节流基准。
 */
public class WidgetPublisher {
    private final Context context;
    private final WidgetStateStore store;
    private final Settings settings;
    private final WidgetPublishPolicy policy = new WidgetPublishPolicy();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Clock clock = Clock.SYSTEM;

    private Boolean lastCarConnected;
    private boolean lastFuelKnown;

    public WidgetPublisher(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("context == null");
        }
        this.context = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        SharedPrefsStore prefs = new SharedPrefsStore(this.context);
        this.store = new WidgetStateStoreImpl(prefs, Clock.SYSTEM);
        this.settings = new Settings(prefs);
    }

    /** 车况/油量变化入口（任意线程）：写入缓存并在节流允许时推送小工具。 */
    public void onVehicleState(final VehicleSnapshot vehicle, final FuelReader.Reading fuel) {
        if (vehicle == null) {
            return;
        }
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                handleVehicle(vehicle, fuel);
            }
        });
    }

    /** 胎压变化入口（任意线程）：按 1000ms 节流合并后写入缓存并推送。 */
    public void onTyresChanged(final TyreState[] tyres) {
        if (tyres == null) {
            return;
        }
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                long now = clock.now();
                if (!policy.onTyreChanged(now)) {
                    return;
                }
                store.updateTyres(tyres);
                renderAndPush(now);
            }
        });
    }

    /** 服务启动/停止：写 serviceAlive 并立即推送（“服务未运行”/恢复实时）。 */
    public void onServiceAlive(final boolean alive) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                long now = clock.now();
                store.markServiceAlive(alive, now);
                renderAndPush(now);
            }
        });
    }

    private void handleVehicle(VehicleSnapshot vehicle, FuelReader.Reading fuel) {
        long now = clock.now();
        VehicleSnapshot merged = vehicle;
        float fuelL = Float.NaN;
        if (fuel != null) {
            fuelL = fuel.fuelL;
            merged = vehicle.withFuel(fuel.fuelL, fuel.tankCapacityL, fuel.fuelPercent,
                    fuel.rangeKm, fuel.updatedAtMs);
        }
        boolean connectionChanged = lastCarConnected == null
                || lastCarConnected.booleanValue() != vehicle.carConnected;
        lastCarConnected = Boolean.valueOf(vehicle.carConnected);
        boolean fuelKnown = !Float.isNaN(fuelL) && !Float.isInfinite(fuelL) && fuelL >= 0f;
        boolean fuelBecameKnown = fuelKnown && !lastFuelKnown;
        lastFuelKnown = fuelKnown;

        boolean policyDue = policy.onVehicleChanged(now, fuelL);
        boolean forcePublish = connectionChanged || fuelBecameKnown;
        if (!policyDue && !forcePublish) {
            return;
        }
        if (forcePublish && !policyDue) {
            policy.markPublished(now, fuelL);
        }
        store.updateVehicle(merged);
        renderAndPush(now);
    }

    private void renderAndPush(long nowMs) {
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            int[] ids = manager.getAppWidgetIds(
                    new ComponentName(context, TpmsWidgetProvider.class));
            if (ids == null || ids.length == 0) {
                return;
            }
            WidgetSnapshot snapshot = store.load();
            String unit = settings.getTpmsUnit();
            for (int id : ids) {
                boolean compact = WidgetRenderer.isCompact(context, id);
                RemoteViews views = WidgetRenderer.build(context, snapshot, nowMs, unit, compact);
                manager.updateAppWidget(id, views);
            }
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_WIDGET, "小工具推送失败: " + e.getClass().getSimpleName());
        }
    }
}
