package com.lynkco.e03app.car;

import com.lynkco.e03app.util.AppLog;
import com.lynkco.e03app.util.Clock;

/**
 * S2-1/S2-9 驾驶模式恢复状态机（对应 SDD 5.4，ADR-0007）。
 * 单开关「恢复上次驾驶模式」；上电/首次连接进入启动保护窗口，窗口内驻车时写回上次模式并重试；
 * 只写三个合法模式；车速 <1 km/h 才写；写前读、写后 1 秒回读；单次最多 1 次重试；写入冷却 3 秒；
 * 窗口外运行期模式变化只更新 last_drive_mode，不写回、不拉回。
 */
public class DriveModeGuard implements DriveModeController {
    public static final long WRITE_COOLDOWN_MS = 3000L;
    public static final long ECHO_IGNORE_MS = 2000L;
    public static final long DEFAULT_READBACK_DELAY_MS = 1000L;
    public static final long DEFAULT_STARTUP_WINDOW_MS = 15000L;
    public static final float PARK_SPEED_LIMIT_KPH = 1f;
    /** 首次写入 + 1 次重试。 */
    public static final int MAX_ATTEMPTS = 2;

    public static final int STATE_DISABLED = 0;
    public static final int STATE_IDLE = 1;
    public static final int STATE_EVALUATING = 2;
    public static final int STATE_PARK_CHECK = 3;
    public static final int STATE_WRITING = 4;
    public static final int STATE_RETRY = 5;
    public static final int STATE_SUSPENDED = 6;

    private final CarGateway gateway;
    private final Clock clock;
    private final DriveModeSettings settings;
    private final long readbackDelayMs;
    private final long startupWindowMs;

    private volatile int state;
    private long lastWriteAtMs = -1L;
    private long startupWindowUntilMs = -1L;
    private boolean startupPending;
    /** 上电首次合法模式（ECU 基线）；窗口内偏离基线视为用户手动选择。 */
    private int startupBaselineMode = CarConstants.MODE_UNKNOWN;

    public DriveModeGuard(CarGateway gateway, Clock clock, DriveModeSettings settings) {
        this(gateway, clock, settings, DEFAULT_READBACK_DELAY_MS, DEFAULT_STARTUP_WINDOW_MS);
    }

    public DriveModeGuard(CarGateway gateway, Clock clock, DriveModeSettings settings,
                          long readbackDelayMs) {
        this(gateway, clock, settings, readbackDelayMs, DEFAULT_STARTUP_WINDOW_MS);
    }

    public DriveModeGuard(CarGateway gateway, Clock clock, DriveModeSettings settings,
                          long readbackDelayMs, long startupWindowMs) {
        if (gateway == null) {
            throw new IllegalArgumentException("gateway == null");
        }
        if (clock == null) {
            throw new IllegalArgumentException("clock == null");
        }
        if (settings == null) {
            throw new IllegalArgumentException("settings == null");
        }
        if (readbackDelayMs < 0L) {
            throw new IllegalArgumentException("readbackDelayMs < 0");
        }
        if (startupWindowMs < 0L) {
            throw new IllegalArgumentException("startupWindowMs < 0");
        }
        this.gateway = gateway;
        this.clock = clock;
        this.settings = settings;
        this.readbackDelayMs = readbackDelayMs;
        this.startupWindowMs = startupWindowMs;
        this.state = settings.isRestoreEnabled() ? STATE_IDLE : STATE_DISABLED;
    }

    public int getState() {
        return state;
    }

    public long getLastWriteAtMs() {
        return lastWriteAtMs;
    }

    public long getStartupWindowMs() {
        return startupWindowMs;
    }

    @Override
    public int readMode() {
        Integer raw = safeReadFunction(CarConstants.FUNC_DRIVE_MODE);
        return raw == null ? CarConstants.MODE_UNKNOWN
                : CarRepository.normalizeDriveMode(raw.intValue());
    }

    @Override
    public synchronized void setRestoreEnabled(boolean enabled) {
        settings.setRestoreEnabled(enabled);
        startupPending = false;
        startupWindowUntilMs = -1L;
        startupBaselineMode = CarConstants.MODE_UNKNOWN;
        state = enabled ? STATE_IDLE : STATE_DISABLED;
        AppLog.i(AppLog.TAG_CAR, "恢复上次驾驶模式开关: " + enabled + " state=" + state);
    }

    @Override
    public synchronized boolean isStartupPending() {
        return startupPending;
    }

    /**
     * 首次连接（上电时序适配，ADR-0010）：
     * 仅上电会话执行自动恢复；记首次合法模式为 ECU 基线，基线为运动（ECU 默认不会运动）视为用户在
     * Android 启动期间手动选择并直接采纳；否则打开启动保护窗口并立即评估。
     * 非上电会话（服务行程中途启动）跳过自动恢复，仅运行期跟随。
     */
    @Override
    public synchronized void onStartup(boolean powerOnCycle) {
        startupBaselineMode = CarConstants.MODE_UNKNOWN;
        if (!settings.isRestoreEnabled()) {
            startupPending = false;
            state = STATE_DISABLED;
            AppLog.d(AppLog.TAG_CAR, "驾驶模式恢复跳过：开关关闭");
            return;
        }
        if (!powerOnCycle) {
            startupPending = false;
            startupWindowUntilMs = -1L;
            state = STATE_IDLE;
            AppLog.i(AppLog.TAG_CAR, "非上电会话（服务中途启动），跳过自动恢复");
            return;
        }
        Integer currentRaw = safeReadFunction(CarConstants.FUNC_DRIVE_MODE);
        int baseline = currentRaw == null ? CarConstants.MODE_UNKNOWN
                : CarRepository.normalizeDriveMode(currentRaw.intValue());
        if (isValidMode(baseline)) {
            startupBaselineMode = baseline;
            if (baseline == CarConstants.MODE_SPORT) {
                settings.setLastMode(baseline);
                startupPending = false;
                state = STATE_IDLE;
                AppLog.i(AppLog.TAG_CAR, "adoptSportAtBoot last=" + baseline
                        + "（视为启动期间用户选择，跳过恢复）");
                return;
            }
        }
        startupPending = true;
        startupWindowUntilMs = clock.now() + startupWindowMs;
        state = STATE_IDLE;
        AppLog.i(AppLog.TAG_CAR, "启动保护窗口开启 " + startupWindowMs + "ms last="
                + settings.getLastMode() + " baseline=" + startupBaselineMode);
        evaluate("connect");
    }

    /** 启动保护窗口内的评估/重试；信号未就绪或非驻车时保留 pending，窗口结束后放弃。 */
    @Override
    public synchronized void evaluate(String trigger) {
        if (!settings.isRestoreEnabled()) {
            startupPending = false;
            state = STATE_DISABLED;
            AppLog.d(AppLog.TAG_CAR, "恢复评估跳过：开关关闭 trigger=" + trigger);
            return;
        }
        if (!startupPending) {
            AppLog.d(AppLog.TAG_CAR, "恢复评估跳过：无待恢复任务 trigger=" + trigger);
            return;
        }
        if (startupWindowUntilMs >= 0L && clock.now() > startupWindowUntilMs) {
            startupPending = false;
            state = STATE_IDLE;
            AppLog.w(AppLog.TAG_CAR, "启动保护窗口结束，放弃恢复 last="
                    + settings.getLastMode() + " trigger=" + trigger);
            return;
        }
        state = STATE_EVALUATING;
        int target = settings.getLastMode();
        if (!isValidMode(target)) {
            startupPending = false;
            state = STATE_IDLE;
            AppLog.w(AppLog.TAG_CAR, "恢复评估跳过：上次模式非法 " + target + " trigger=" + trigger);
            return;
        }
        if (isCoolingDown()) {
            state = STATE_IDLE;
            AppLog.i(AppLog.TAG_CAR, "恢复评估跳过：写入冷却中 trigger=" + trigger);
            return;
        }
        state = STATE_PARK_CHECK;
        Float speed = safeReadSensor(CarConstants.SENSOR_CAR_SPEED);
        if (!isParked(speed)) {
            state = STATE_IDLE;
            AppLog.w(AppLog.TAG_CAR, "恢复暂缓：notParked speed=" + speed
                    + " trigger=" + trigger);
            return;
        }
        Integer current = safeReadFunction(CarConstants.FUNC_DRIVE_MODE);
        if (current == null || !isValidMode(current.intValue())) {
            state = STATE_IDLE;
            AppLog.w(AppLog.TAG_CAR, "恢复评估跳过：当前模式不可读 trigger=" + trigger);
            return;
        }
        int currentMode = current.intValue();
        if (startupBaselineMode == CarConstants.MODE_UNKNOWN) {
            startupBaselineMode = currentMode;
            if (currentMode == CarConstants.MODE_SPORT) {
                adoptUserMode(currentMode, "boot_sport");
                return;
            }
        } else if (currentMode != startupBaselineMode) {
            adoptUserMode(currentMode, "baseline_changed");
            return;
        }
        if (currentMode == target) {
            startupPending = false;
            state = STATE_IDLE;
            AppLog.i(AppLog.TAG_CAR, "恢复完成：当前已是上次模式 " + target);
            return;
        }
        apply(target, currentMode, trigger);
    }

    /** 启动保护窗口到期：停止恢复，交由运行期跟随逻辑处理。 */
    @Override
    public synchronized void onStartupWindowEnd() {
        if (startupPending) {
            startupPending = false;
            state = settings.isRestoreEnabled() ? STATE_IDLE : STATE_DISABLED;
            AppLog.w(AppLog.TAG_CAR, "启动保护窗口结束，未完成恢复 last="
                    + settings.getLastMode());
        }
    }

    /** 启动期间识别到用户手动选择：立即采纳，停止恢复，不拉回。 */
    private void adoptUserMode(int mode, String reason) {
        if (!isValidMode(mode)) {
            return;
        }
        settings.setLastMode(mode);
        startupPending = false;
        state = settings.isRestoreEnabled() ? STATE_IDLE : STATE_DISABLED;
        AppLog.i(AppLog.TAG_CAR, "采纳启动期间用户模式 reason=" + reason + " mode=" + mode);
    }

    /** UI 手动切换：同样走驻车校验与回读；成功后同步更新 last_drive_mode。 */
    @Override
    public synchronized boolean requestApply(int mode) {
        if (!isValidMode(mode)) {
            AppLog.w(AppLog.TAG_CAR, "手动切换拒绝：模式非法 " + mode);
            return false;
        }
        if (isCoolingDown()) {
            AppLog.i(AppLog.TAG_CAR, "手动切换拒绝：写入冷却中");
            return false;
        }
        Float speed = safeReadSensor(CarConstants.SENSOR_CAR_SPEED);
        if (!isParked(speed)) {
            AppLog.w(AppLog.TAG_CAR, "手动切换拒绝：notParked speed=" + speed);
            return false;
        }
        Integer current = safeReadFunction(CarConstants.FUNC_DRIVE_MODE);
        if (current == null || !isValidMode(current.intValue())) {
            AppLog.w(AppLog.TAG_CAR, "手动切换拒绝：当前模式不可读");
            return false;
        }
        if (current.intValue() == mode) {
            settings.setLastMode(mode);
            return true;
        }
        boolean applied = apply(mode, current.intValue(), "manual");
        if (!applied) {
            return false;
        }
        settings.setLastMode(mode);
        return true;
    }

    /**
     * 运行期模式观察：启动保护窗口内只忽略首次 ECU 基线（重复出现）；若偏离基线或尚未记录基线，
     * 视为用户手动选择并采纳、停止恢复；自身写入 2 秒回声窗口内忽略；其余合法变化只更新
     * last_drive_mode，不写回（SDD 5.4.2 / ADR-0010）。
     */
    @Override
    public synchronized void onModeObserved(int mode) {
        if (!isValidMode(mode)) {
            return;
        }
        if (lastWriteAtMs >= 0L && clock.now() - lastWriteAtMs < ECHO_IGNORE_MS) {
            AppLog.d(AppLog.TAG_CAR, "忽略模式回调回声: " + mode);
            return;
        }
        if (startupPending) {
            if (startupBaselineMode == CarConstants.MODE_UNKNOWN) {
                startupBaselineMode = mode;
                AppLog.d(AppLog.TAG_CAR, "记录上电基线模式: " + mode);
                return;
            }
            if (mode == startupBaselineMode) {
                AppLog.d(AppLog.TAG_CAR, "忽略上电基线/ECU 默认模式观察: " + mode);
                return;
            }
            adoptUserMode(mode, "window_user_change");
            return;
        }
        if (settings.getLastMode() != mode) {
            settings.setLastMode(mode);
            AppLog.i(AppLog.TAG_CAR, "上次驾驶模式跟随: " + mode);
        }
    }

    /** 重连/重新上电后解除暂停，等待下次 onStartup。 */
    public synchronized void onReconnect() {
        startupPending = false;
        state = settings.isRestoreEnabled() ? STATE_IDLE : STATE_DISABLED;
        AppLog.i(AppLog.TAG_CAR, "驾驶模式恢复可用 state=" + state);
    }

    private boolean apply(int target, int before, String trigger) {
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            state = attempt == 1 ? STATE_WRITING : STATE_RETRY;
            long start = clock.now();
            boolean accepted = false;
            try {
                accepted = gateway.writeFunction(CarConstants.FUNC_DRIVE_MODE, target);
            } catch (RuntimeException e) {
                AppLog.w(AppLog.TAG_CAR, "writeFunction(模式) 异常: "
                        + e.getClass().getSimpleName());
            }
            sleepQuietly(readbackDelayMs);
            Integer afterRaw = safeReadFunction(CarConstants.FUNC_DRIVE_MODE);
            int after = afterRaw == null ? CarConstants.MODE_UNKNOWN
                    : CarRepository.normalizeDriveMode(afterRaw.intValue());
            long elapsed = clock.now() - start;
            AppLog.audit(CarConstants.FUNC_DRIVE_MODE, before, target, accepted, after, elapsed);
            AppLog.i(AppLog.TAG_CAR, "AUDIT_CTX trigger=" + trigger
                    + " attempt=" + attempt + " accepted=" + accepted);
            if (after == target) {
                lastWriteAtMs = clock.now();
                startupPending = false;
                state = settings.isRestoreEnabled() ? STATE_IDLE : STATE_DISABLED;
                AppLog.i(AppLog.TAG_CAR, "模式写入成功: " + before + " -> " + target);
                return true;
            }
            AppLog.w(AppLog.TAG_CAR, "模式回读不一致: target=" + target + " after=" + after
                    + " attempt=" + attempt);
        }
        startupPending = false;
        state = STATE_SUSPENDED;
        AppLog.w(AppLog.TAG_CAR, "模式写入连续失败，暂停至下次上电/重连 trigger=" + trigger);
        return false;
    }

    private boolean isCoolingDown() {
        return lastWriteAtMs >= 0L && clock.now() - lastWriteAtMs < WRITE_COOLDOWN_MS;
    }

    /** 驻车判定：车速 <1 km/h 才允许写入；不可读、NaN、负值之外的异常值一律视为非驻车。 */
    public static boolean isParked(Float speedKph) {
        if (speedKph == null) {
            return false;
        }
        float value = speedKph.floatValue();
        if (Float.isNaN(value) || Float.isInfinite(value) || value < 0f) {
            return false;
        }
        return value < PARK_SPEED_LIMIT_KPH;
    }

    public static boolean isValidMode(int mode) {
        return mode == CarConstants.MODE_ECO || mode == CarConstants.MODE_COMFORT
                || mode == CarConstants.MODE_SPORT;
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

    private static void sleepQuietly(long millis) {
        if (millis <= 0L) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
