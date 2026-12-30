package com.lynkco.e03app.data;

/** S3-4 小工具推送节流策略 L2 测试（纯 JVM）。 */
public final class WidgetPublishPolicyTests {
    private static final long T0 = 1000000L;

    private WidgetPublishPolicyTests() {
    }

    public static void run() {
        // 胎压 1000ms 节流
        WidgetPublishPolicy tyre = new WidgetPublishPolicy();
        check(tyre.onTyreChanged(T0), "胎压首次立即推送");
        check(!tyre.onTyreChanged(T0 + 999L), "胎压 999ms 抑制");
        check(tyre.onTyreChanged(T0 + 1000L), "胎压 1000ms 放行");
        check(!tyre.onTyreChanged(T0 + 1001L), "放行后立即再抑制");
        check(tyre.onTyreChanged(T0 + 2000L), "胎压再次到点放行");

        // 车况首次与 30s 节流
        WidgetPublishPolicy vehicle = new WidgetPublishPolicy();
        check(vehicle.onVehicleChanged(T0, 22.0f), "车况首次立即推送");
        check(!vehicle.onVehicleChanged(T0 + 29999L, 22.0f), "30s 内同油量抑制");
        check(vehicle.onVehicleChanged(T0 + 30000L, 22.0f), "30s 到点放行");
        check(!vehicle.onVehicleChanged(T0 + 30100L, 22.0f), "放行后重新计时");

        // 油量变化 >0.5L 立即
        WidgetPublishPolicy fuel = new WidgetPublishPolicy();
        check(fuel.onVehicleChanged(T0, 22.0f), "油量首次立即");
        check(!fuel.onVehicleChanged(T0 + 100L, 22.5f), "变化恰好 0.5L 不立即");
        check(fuel.onVehicleChanged(T0 + 200L, 22.6f), "变化 >0.5L 立即");
        check(!fuel.onVehicleChanged(T0 + 300L, 22.1f), "距基准恰好 0.5L 不立即");
        check(fuel.onVehicleChanged(T0 + 400L, 22.0f), "下降 >0.5L 立即");

        // 油量不可用按时间节流
        WidgetPublishPolicy nan = new WidgetPublishPolicy();
        check(nan.onVehicleChanged(T0, 22.0f), "油量首次");
        check(!nan.onVehicleChanged(T0 + 1000L, Float.NaN), "NaN 油量不立即");
        check(nan.onVehicleChanged(T0 + 30000L, Float.NaN), "NaN 油量 30s 放行");
        check(!nan.onVehicleChanged(T0 + 30100L, 23.0f), "不可用后基准清零不立即");
        check(nan.onVehicleChanged(T0 + 60000L, 23.0f), "30s 到点放行");
        check(!nan.onVehicleChanged(T0 + 60100L, -1.0f), "负油量不可用不立即");

        // 时钟回拨按到期处理
        WidgetPublishPolicy rollback = new WidgetPublishPolicy();
        check(rollback.onTyreChanged(T0), "首次胎压");
        check(rollback.onTyreChanged(T0 - 1L), "胎压时钟回拨按到期");
        check(rollback.onVehicleChanged(T0, 22.0f), "首次车况");
        check(rollback.onVehicleChanged(T0 - 1L, 22.0f), "车况时钟回拨按到期");

        // 两路计时相互独立
        WidgetPublishPolicy independent = new WidgetPublishPolicy();
        check(independent.onVehicleChanged(T0, 22.0f), "车况首次");
        check(independent.onTyreChanged(T0 + 100L), "胎压不受车况计时影响");
        check(!independent.onVehicleChanged(T0 + 200L, 22.0f), "车况仍按自身计时");

        // 外部强制推送后同步节流基准
        WidgetPublishPolicy forced = new WidgetPublishPolicy();
        check(forced.onVehicleChanged(T0, 22.0f), "强制推送前首次");
        forced.markPublished(T0 + 500L, 23.0f);
        check(!forced.onVehicleChanged(T0 + 600L, 22.6f), "同步基准后差 0.4L 不立即");
        check(forced.onVehicleChanged(T0 + 700L, 22.4f), "同步基准后差 0.6L 立即");
        System.out.println("WidgetPublishPolicyTests: 30 assertions passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
