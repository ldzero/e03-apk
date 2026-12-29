package com.lynkco.e03app.car;

import com.lynkco.e03app.data.VehicleSnapshot;
import com.lynkco.e03app.util.AppLog;
import com.lynkco.e03app.util.Clock;

import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/**
 * 车况聚合：500ms 轮询模式/ISS/车速/总里程，功能回调后 80ms 复核模式，异常保留旧值。
 */
public class CarRepository {
    public static final long DEFAULT_POLL_INTERVAL_MS = 500L;
    public static final long DEFAULT_MODE_VERIFY_DELAY_MS = 80L;

    public interface Listener {
        void onVehicleChanged(VehicleSnapshot snapshot);
    }

    private final CarGateway gateway;
    private final Clock clock;
    private final long pollIntervalMs;
    private final long modeVerifyDelayMs;
    private final Object pollLock = new Object();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<Listener>();

    private final FunctionWatcher watcher = new FunctionWatcher() {
        @Override
        public void onFunctionChanged(int func, int zone, int value) {
            handleFunctionChanged(func, zone, value);
        }
    };

    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            pollOnce();
        }
    };

    private volatile VehicleSnapshot snapshot = VehicleSnapshot.empty(null);
    private volatile boolean started;
    private ScheduledExecutorService scheduler;

    public CarRepository(CarGateway gateway, Clock clock) {
        this(gateway, clock, DEFAULT_POLL_INTERVAL_MS, DEFAULT_MODE_VERIFY_DELAY_MS);
    }

    public CarRepository(CarGateway gateway, Clock clock, long pollIntervalMs,
                         long modeVerifyDelayMs) {
        if (gateway == null) {
            throw new IllegalArgumentException("gateway == null");
        }
        if (clock == null) {
            throw new IllegalArgumentException("clock == null");
        }
        if (pollIntervalMs <= 0L || modeVerifyDelayMs <= 0L) {
            throw new IllegalArgumentException("intervals must be > 0");
        }
        this.gateway = gateway;
        this.clock = clock;
        this.pollIntervalMs = pollIntervalMs;
        this.modeVerifyDelayMs = modeVerifyDelayMs;
    }

    public void start() {
        synchronized (pollLock) {
            if (started) {
                return;
            }
            started = true;
            scheduler = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
                @Override
                public Thread newThread(Runnable runnable) {
                    Thread thread = new Thread(runnable, "e03-repo");
                    thread.setDaemon(true);
                    return thread;
                }
            });
            gateway.registerFunctionWatcher(watcher);
            gateway.connect();
            scheduler.scheduleWithFixedDelay(pollTask, 0L, pollIntervalMs, TimeUnit.MILLISECONDS);
            AppLog.i(AppLog.TAG_CAR, "CarRepository start poll=" + pollIntervalMs + "ms");
        }
    }

    public void stop() {
        ScheduledExecutorService toStop;
        synchronized (pollLock) {
            if (!started) {
                return;
            }
            started = false;
            toStop = scheduler;
            scheduler = null;
        }
        gateway.unregisterFunctionWatcher(watcher);
        gateway.disconnect();
        if (toStop != null) {
            toStop.shutdownNow();
        }
        AppLog.i(AppLog.TAG_CAR, "CarRepository stop");
    }

    public boolean isStarted() {
        return started;
    }

    public VehicleSnapshot getSnapshot() {
        return snapshot;
    }

    public void addListener(Listener listener) {
        if (listener != null) {
            listeners.addIfAbsent(listener);
        }
    }

    public void removeListener(Listener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    /** 立即触发一次重连与刷新（供重试入口使用）。 */
    public void retry() {
        AppLog.i(AppLog.TAG_CAR, "手动重试车控连接");
        gateway.connect();
        ScheduledExecutorService current;
        synchronized (pollLock) {
            current = scheduler;
        }
        if (current != null && !current.isShutdown()) {
            try {
                current.execute(pollTask);
            } catch (RuntimeException e) {
                AppLog.w(AppLog.TAG_CAR, "调度刷新失败: " + e.getClass().getSimpleName());
            }
        }
    }

    /** 同步刷新一次，供轮询线程与 L2 测试使用。 */
    public void refreshOnce() {
        pollOnce();
    }

    private void pollOnce() {
        synchronized (pollLock) {
            if (!started) {
                return;
            }
            VehicleSnapshot previous = snapshot;
            if (!gateway.isConnected()) {
                if (previous.carConnected || previous.error == null) {
                    VehicleSnapshot disconnected = previous.withConnection(false, "未连接");
                    publish(disconnected);
                    AppLog.w(AppLog.TAG_CAR, "车控未连接，标记数据不可用");
                }
                return;
            }

            Integer rawMode = safeReadFunction(CarConstants.FUNC_DRIVE_MODE);
            Integer rawIss = safeReadFunction(CarConstants.FUNC_ENGINE_STOP_START);
            Float rawSpeed = safeReadSensor(CarConstants.SENSOR_CAR_SPEED);
            Float rawOdo = safeReadSensor(CarConstants.SENSOR_ODOMETER);

            boolean anyRaw = rawMode != null || rawIss != null || rawSpeed != null || rawOdo != null;
            int mode = rawMode == null ? previous.driveMode : normalizeDriveMode(rawMode);
            int iss = rawIss == null ? previous.iss : normalizeIss(rawIss);
            float speed = applyFloat(rawSpeed, previous.speedKph);
            float odo = applyFloat(rawOdo, previous.odometerKm);
            long updatedAt = anyRaw ? clock.now() : previous.updatedAtMs;
            String error = anyRaw ? null : "读取失败";
            boolean connectionChanged = !previous.carConnected;
            VehicleSnapshot next = previous.withCore(mode, iss, speed, odo, updatedAt, error);
            if (!next.sameCore(previous)) {
                publish(next);
                if (connectionChanged) {
                    AppLog.i(AppLog.TAG_CAR, "车控已连接");
                }
                logChange("模式", previous.driveMode, mode);
                logChange("ISS", previous.iss, iss);
            } else if (connectionChanged) {
                publish(next);
                AppLog.i(AppLog.TAG_CAR, "车控已连接");
            }
        }
    }

    private void handleFunctionChanged(int func, int zone, int value) {
        if (func == CarConstants.FUNC_DRIVE_MODE) {
            AppLog.i(AppLog.TAG_CAR, "模式回调 zone=" + zone + " value=" + value);
            scheduleModeVerify(value);
        } else if (func == CarConstants.FUNC_ENGINE_STOP_START) {
            AppLog.i(AppLog.TAG_CAR, "ISS 回调 zone=" + zone + " value=" + value);
            pollOnce();
        }
    }

    private void scheduleModeVerify(final int callbackValue) {
        ScheduledExecutorService current;
        synchronized (pollLock) {
            if (!started) {
                return;
            }
            current = scheduler;
        }
        if (current == null || current.isShutdown()) {
            return;
        }
        try {
            current.schedule(new Runnable() {
                @Override
                public void run() {
                    verifyMode(callbackValue);
                }
            }, modeVerifyDelayMs, TimeUnit.MILLISECONDS);
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_CAR, "调度模式复核失败: " + e.getClass().getSimpleName());
        }
    }

    void verifyMode(int callbackValue) {
        synchronized (pollLock) {
            if (!started) {
                return;
            }
            Integer verifiedRaw = safeReadFunction(CarConstants.FUNC_DRIVE_MODE);
            int verifiedMode = verifiedRaw == null
                    ? normalizeDriveMode(callbackValue) : normalizeDriveMode(verifiedRaw);
            int callbackMode = normalizeDriveMode(callbackValue);
            int finalMode = verifiedMode;
            AppLog.i(AppLog.TAG_CAR, "模式复核 callback=" + callbackMode
                    + " verified=" + verifiedMode + " final=" + finalMode);
            VehicleSnapshot previous = snapshot;
            if (!previous.carConnected) {
                return;
            }
            if (previous.driveMode != finalMode || previous.updatedAtMs != clock.now()) {
                long verifiedAt = clock.now();
                VehicleSnapshot next = previous.withCore(finalMode, previous.iss,
                        previous.speedKph, previous.odometerKm, verifiedAt, null);
                publish(next);
                logChange("模式(复核)", previous.driveMode, finalMode);
            }
        }
    }

    private Integer safeReadFunction(int func) {
        try {
            return gateway.readFunction(func);
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_CAR, "readFunction(" + func + ") 异常: "
                    + e.getClass().getSimpleName());
            return null;
        }
    }

    private Float safeReadSensor(int sensorType) {
        try {
            return gateway.readSensor(sensorType);
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_CAR, "readSensor(" + sensorType + ") 异常: "
                    + e.getClass().getSimpleName());
            return null;
        }
    }

    private void publish(VehicleSnapshot next) {
        snapshot = next;
        for (Listener listener : listeners) {
            try {
                listener.onVehicleChanged(next);
            } catch (RuntimeException e) {
                AppLog.e(AppLog.TAG_CAR, "车况监听处理异常", e);
            }
        }
    }

    private void logChange(String name, int before, int after) {
        if (before != after) {
            AppLog.i(AppLog.TAG_CAR, name + " 变更: " + before + " -> " + after);
        }
    }

    private static float applyFloat(Float raw, float previous) {
        if (raw == null) {
            return previous;
        }
        float value = raw.floatValue();
        if (Float.isNaN(value) || Float.isInfinite(value) || value < 0f) {
            return Float.NaN;
        }
        return value;
    }

    public static int normalizeDriveMode(int raw) {
        if (raw == CarConstants.MODE_ECO || raw == CarConstants.MODE_COMFORT
                || raw == CarConstants.MODE_SPORT) {
            return raw;
        }
        return CarConstants.MODE_UNKNOWN;
    }

    public static int normalizeIss(int raw) {
        if (raw == CarConstants.ISS_OFF || raw == CarConstants.ISS_ON) {
            return raw;
        }
        return CarConstants.ISS_UNKNOWN;
    }
}
