package com.lynkco.e03app.core;

import android.content.Context;
import android.os.SystemClock;

import com.lynkco.e03app.car.AdaptApiClient;
import com.lynkco.e03app.car.CarConstants;
import com.lynkco.e03app.car.CarRepository;
import com.lynkco.e03app.car.DriveModeGuard;
import com.lynkco.e03app.car.FuelReader;
import com.lynkco.e03app.car.IssGuardStateMachine;
import com.lynkco.e03app.data.Settings;
import com.lynkco.e03app.data.SharedPrefsStore;
import com.lynkco.e03app.data.VehicleSnapshot;
import com.lynkco.e03app.util.AppLog;
import com.lynkco.e03app.util.Clock;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/**
 * 进程内车控会话：由 CoreService 持有生命周期，统一管理车控连接、500ms 轮询、油量刷新
 * 与驾驶模式记忆/ISS 守护；页面只读取快照并提交用户操作（对应 SDD 8.1 / 8.2 / 8.3）。
 */
public final class CarSession {
    public interface ModeApplyCallback {
        void onResult(int mode, boolean ok);
    }

    private static final long FUEL_POLL_MS = 1000L;
    private static final long ISS_RECHECK_DELAY_MS = 2200L;
    private static final long STARTUP_RETRY_MS = 1000L;
    /** Android 开机后 120 秒内视为上电会话（ECU 约 1~2s、车机约 15s 启动，ADR-0010）。 */
    private static final long POWER_ON_SESSION_WINDOW_MS = 120000L;
    private static CarSession instance;

    private final Settings settings;
    private final AdaptApiClient gateway;
    private final CarRepository repository;
    private final FuelReader fuelReader;
    private final DriveModeGuard driveGuard;
    private final IssGuardStateMachine issGuard;
    private final WidgetPublisher widgetPublisher;
    private final ScheduledExecutorService guardExecutor;
    private final Object startLock = new Object();

    private ScheduledExecutorService fuelScheduler;
    private ScheduledFuture<?> startupRetryFuture;
    private ScheduledFuture<?> startupEndFuture;
    private boolean started;
    private boolean hadConnection;
    private int lastMode = CarConstants.MODE_UNKNOWN;
    private int lastIss = CarConstants.ISS_UNKNOWN;

    private final CarRepository.Listener repositoryListener = new CarRepository.Listener() {
        @Override
        public void onVehicleChanged(VehicleSnapshot snapshot) {
            handleSnapshot(snapshot);
        }
    };

    private final Runnable fuelTask = new Runnable() {
        @Override
        public void run() {
            if (!isRunning()) {
                return;
            }
            try {
                fuelReader.refresh();
            } catch (RuntimeException e) {
                AppLog.e(AppLog.TAG_CAR, "油量刷新异常", e);
            }
            widgetPublisher.onVehicleState(repository.getSnapshot(), fuelReader.getReading());
        }
    };

    public static synchronized CarSession get(Context context) {
        if (instance == null) {
            Context app = context.getApplicationContext();
            instance = new CarSession(app != null ? app : context);
        }
        return instance;
    }

    private CarSession(Context context) {
        this.settings = new Settings(new SharedPrefsStore(context));
        this.gateway = new AdaptApiClient(context);
        this.repository = new CarRepository(gateway, Clock.SYSTEM);
        this.fuelReader = new FuelReader(gateway, Clock.SYSTEM, settings.getTankCapacityL(),
                settings.isTankCapacityOverride());
        this.driveGuard = new DriveModeGuard(gateway, Clock.SYSTEM, settings);
        this.issGuard = new IssGuardStateMachine(gateway, Clock.SYSTEM);
        this.widgetPublisher = new WidgetPublisher(context);
        this.guardExecutor = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, "e03-guard");
                thread.setDaemon(true);
                return thread;
            }
        });
    }

    public AdaptApiClient getGateway() {
        return gateway;
    }

    public CarRepository getRepository() {
        return repository;
    }

    public FuelReader getFuelReader() {
        return fuelReader;
    }

    public Settings getSettings() {
        return settings;
    }

    public boolean isRunning() {
        synchronized (startLock) {
            return started;
        }
    }

    /** 由 CoreService 启动时调用；幂等。 */
    public void start() {
        synchronized (startLock) {
            if (started) {
                return;
            }
            started = true;
            hadConnection = false;
            lastMode = CarConstants.MODE_UNKNOWN;
            lastIss = CarConstants.ISS_UNKNOWN;
            cancelStartupTimers();
            issGuard.setEnabled(settings.isIssGuardEnabled());
            repository.addListener(repositoryListener);
            fuelScheduler = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
                @Override
                public Thread newThread(Runnable runnable) {
                    Thread thread = new Thread(runnable, "e03-fuel");
                    thread.setDaemon(true);
                    return thread;
                }
            });
            fuelScheduler.scheduleWithFixedDelay(fuelTask, 0L, FUEL_POLL_MS, TimeUnit.MILLISECONDS);
            repository.start();
            widgetPublisher.onServiceAlive(true);
            AppLog.i(AppLog.TAG_CORE, "CarSession start restore=" + settings.isRestoreLastDriveMode()
                    + " last=" + settings.getLastDriveMode()
                    + " issGuard=" + settings.isIssGuardEnabled());
        }
    }

    /** 由 CoreService 销毁时调用；幂等。 */
    public void stop() {
        ScheduledExecutorService toStop;
        synchronized (startLock) {
            if (!started) {
                return;
            }
            started = false;
            toStop = fuelScheduler;
            fuelScheduler = null;
        }
        repository.removeListener(repositoryListener);
        repository.stop();
        widgetPublisher.onServiceAlive(false);
        cancelStartupTimers();
        if (toStop != null) {
            toStop.shutdownNow();
        }
        AppLog.i(AppLog.TAG_CORE, "CarSession stop");
    }

    /** UI 手动切换驾驶模式（驻车校验与回读由 DriveModeGuard 完成）；回调在 guard 线程触发。 */
    public void requestModeApply(final int mode, final ModeApplyCallback callback) {
        guardExecutor.execute(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                try {
                    ok = driveGuard.requestApply(mode);
                } catch (RuntimeException e) {
                    AppLog.w(AppLog.TAG_CAR, "手动切换异常: " + e.getClass().getSimpleName());
                }
                if (callback != null) {
                    callback.onResult(mode, ok);
                }
            }
        });
    }

    /** 开关「恢复上次驾驶模式」；不立即写车控，仅影响下次上电/启动保护窗口。 */
    public void setRestoreLastDriveMode(final boolean enabled) {
        guardExecutor.execute(new Runnable() {
            @Override
            public void run() {
                settings.setRestoreLastDriveMode(enabled);
                driveGuard.setRestoreEnabled(enabled);
            }
        });
    }

    public void setIssGuardEnabled(final boolean enabled) {
        guardExecutor.execute(new Runnable() {
            @Override
            public void run() {
                settings.setIssGuardEnabled(enabled);
                issGuard.setEnabled(enabled);
            }
        });
    }

    /** 修改油箱标定值（40~80L，非法值忽略）；立即重算容量与百分比。 */
    public void setTankCapacityL(final int liters) {
        guardExecutor.execute(new Runnable() {
            @Override
            public void run() {
                if (!settings.setTankCapacityL(liters)) {
                    return;
                }
                applyTankConfig();
            }
        });
    }

    /** 切换「标定值优先于 ICarInfo」覆盖开关；立即重算容量与百分比。 */
    public void setTankCapacityOverride(final boolean override) {
        guardExecutor.execute(new Runnable() {
            @Override
            public void run() {
                settings.setTankCapacityOverride(override);
                applyTankConfig();
            }
        });
    }

    private void applyTankConfig() {
        fuelReader.setTankConfig(settings.getTankCapacityL(), settings.isTankCapacityOverride());
        try {
            fuelReader.refresh();
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_CAR, "油箱配置变更后刷新失败: " + e.getClass().getSimpleName());
        }
    }

    /** 车况变化分发：连接/重连触发记忆评估，合法模式变化开 ISS 守护窗口，ISS 变化交给守护。 */
    private void handleSnapshot(VehicleSnapshot snapshot) {
        widgetPublisher.onVehicleState(snapshot, fuelReader.getReading());
        if (!snapshot.carConnected) {
            hadConnection = false;
            lastMode = CarConstants.MODE_UNKNOWN;
            lastIss = CarConstants.ISS_UNKNOWN;
            return;
        }
        final boolean firstConnect = !hadConnection;
        final int mode = snapshot.driveMode;
        final int iss = snapshot.iss;
        boolean modeValid = DriveModeGuard.isValidMode(mode);
        boolean prevModeValid = DriveModeGuard.isValidMode(lastMode);
        final boolean modeChanged = modeValid && prevModeValid && mode != lastMode;
        final boolean issChanged = iss != lastIss;
        hadConnection = true;
        lastMode = mode;
        lastIss = iss;

        if (firstConnect) {
            beginStartupSequence(mode);
            return;
        }
        if (modeValid && (!prevModeValid || modeChanged)) {
            guardExecutor.execute(new Runnable() {
                @Override
                public void run() {
                    issGuard.onDriveModeChanged(mode);
                    driveGuard.onModeObserved(mode);
                }
            });
        }
        if (issChanged) {
            scheduleIssCheck(iss);
        }
    }

    /**
     * 首次连接序列（ADR-0010）：以 Android 开机时长判定是否上电会话；
     * 仅上电会话执行自动恢复与上电关闭 ISS；服务中途启动跳过两者，只运行期跟随。
     */
    private void beginStartupSequence(final int startupMode) {
        guardExecutor.execute(new Runnable() {
            @Override
            public void run() {
                cancelStartupTimers();
                boolean powerOnCycle =
                        SystemClock.elapsedRealtime() < POWER_ON_SESSION_WINDOW_MS;
                driveGuard.onStartup(powerOnCycle);
                if (!powerOnCycle) {
                    AppLog.i(AppLog.TAG_CAR, "非上电会话：跳过自动恢复与上电关闭 ISS");
                    return;
                }
                int effectiveMode = driveGuard.readMode();
                if (!DriveModeGuard.isValidMode(effectiveMode)) {
                    effectiveMode = startupMode;
                }
                if (DriveModeGuard.isValidMode(effectiveMode)) {
                    issGuard.onDriveModeChanged(effectiveMode);
                }
                startupRetryFuture = guardExecutor.scheduleWithFixedDelay(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            if (!isRunning() || !repository.getSnapshot().carConnected) {
                                return;
                            }
                            if (driveGuard.isStartupPending()) {
                                driveGuard.evaluate("startup_retry");
                            }
                        } catch (RuntimeException e) {
                            AppLog.e(AppLog.TAG_CAR, "启动恢复重试异常", e);
                        }
                    }
                }, STARTUP_RETRY_MS, STARTUP_RETRY_MS, TimeUnit.MILLISECONDS);
                startupEndFuture = guardExecutor.schedule(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            driveGuard.onStartupWindowEnd();
                            if (startupRetryFuture != null) {
                                startupRetryFuture.cancel(false);
                                startupRetryFuture = null;
                            }
                        } catch (RuntimeException e) {
                            AppLog.e(AppLog.TAG_CAR, "启动保护窗口结束处理异常", e);
                        }
                    }
                }, driveGuard.getStartupWindowMs(), TimeUnit.MILLISECONDS);
            }
        });
    }

    private void cancelStartupTimers() {
        if (startupRetryFuture != null) {
            startupRetryFuture.cancel(false);
            startupRetryFuture = null;
        }
        if (startupEndFuture != null) {
            startupEndFuture.cancel(false);
            startupEndFuture = null;
        }
    }

    /** ISS 变化交给守护；ISS=1 时追加一次延迟复核，覆盖写回失败或车机二次置 1 的情况。 */
    private void scheduleIssCheck(final int iss) {
        guardExecutor.execute(new Runnable() {
            @Override
            public void run() {
                issGuard.onIssChanged(iss);
            }
        });
        if (iss != CarConstants.ISS_ON) {
            return;
        }
        guardExecutor.schedule(new Runnable() {
            @Override
            public void run() {
                VehicleSnapshot latest = repository.getSnapshot();
                if (latest.carConnected && latest.iss == CarConstants.ISS_ON) {
                    AppLog.i(AppLog.TAG_CAR, "ISS 延迟复核：仍为 1，再次交给守护");
                    issGuard.onIssChanged(CarConstants.ISS_ON);
                }
            }
        }, ISS_RECHECK_DELAY_MS, TimeUnit.MILLISECONDS);
    }
}
