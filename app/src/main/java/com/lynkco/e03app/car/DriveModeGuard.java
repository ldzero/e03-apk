package com.lynkco.e03app.car;

import com.lynkco.e03app.util.AppLog;
import com.lynkco.e03app.util.Clock;

/**
 * S2-1 驾驶模式记忆状态机（对应 SDD 5.4）。
 * 只写三个合法模式；车速 <1 km/h 才写；写前读、写后延时回读；单轮最多 1 次重试；写入冷却 3 秒。
 */
public class DriveModeGuard implements DriveModeController {
    public static final long WRITE_COOLDOWN_MS = 3000L;
    public static final long ECHO_IGNORE_MS = 2000L;
    public static final long DEFAULT_READBACK_DELAY_MS = 1000L;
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

    private volatile int state;
    private long lastWriteAtMs = -1L;

    public DriveModeGuard(CarGateway gateway, Clock clock, DriveModeSettings settings) {
        this(gateway, clock, settings, DEFAULT_READBACK_DELAY_MS);
    }

    public DriveModeGuard(CarGateway gateway, Clock clock, DriveModeSettings settings,
                          long readbackDelayMs) {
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
        this.gateway = gateway;
        this.clock = clock;
        this.settings = settings;
        this.readbackDelayMs = readbackDelayMs;
        this.state = settings.isMemoryEnabled() ? STATE_IDLE : STATE_DISABLED;
    }

    public int getState() {
        return state;
    }

    public long getLastWriteAtMs() {
        return lastWriteAtMs;
    }

    @Override
    public int readMode() {
        Integer raw = safeReadFunction(CarConstants.FUNC_DRIVE_MODE);
        return raw == null ? CarConstants.MODE_UNKNOWN
                : CarRepository.normalizeDriveMode(raw.intValue());
    }

    @Override
    public synchronized void setMemoryEnabled(boolean enabled) {
        settings.setMemoryEnabled(enabled);
        state = enabled ? STATE_IDLE : STATE_DISABLED;
        AppLog.i(AppLog.TAG_CAR, "模式记忆开关: " + enabled + " state=" + state);
    }

    @Override
    public synchronized void setTargetMode(int mode) {
        if (!isValidMode(mode)) {
            AppLog.w(AppLog.TAG_CAR, "忽略非法目标模式: " + mode);
            return;
        }
        settings.setTargetMode(mode);
        AppLog.i(AppLog.TAG_CAR, "目标模式更新: " + mode);
    }

    /** 记忆触发点：服务启动首次连接、重连成功、模式由非法恢复合法。 */
    @Override
    public synchronized void evaluate(String trigger) {
        if (!settings.isMemoryEnabled()) {
            state = STATE_DISABLED;
            AppLog.d(AppLog.TAG_CAR, "记忆评估跳过：开关关闭 trigger=" + trigger);
            return;
        }
        state = STATE_EVALUATING;
        int target = settings.getTargetMode();
        if (!isValidMode(target)) {
            state = STATE_IDLE;
            AppLog.w(AppLog.TAG_CAR, "记忆评估跳过：目标模式非法 " + target + " trigger=" + trigger);
            return;
        }
        if (isCoolingDown()) {
            state = STATE_IDLE;
            AppLog.i(AppLog.TAG_CAR, "记忆评估跳过：写入冷却中 trigger=" + trigger);
            return;
        }
        state = STATE_PARK_CHECK;
        Float speed = safeReadSensor(CarConstants.SENSOR_CAR_SPEED);
        if (!isParked(speed)) {
            state = STATE_IDLE;
            AppLog.w(AppLog.TAG_CAR, "记忆写入放弃：notParked speed=" + speed
                    + " trigger=" + trigger);
            return;
        }
        Integer current = safeReadFunction(CarConstants.FUNC_DRIVE_MODE);
        if (current == null || !isValidMode(current.intValue())) {
            state = STATE_IDLE;
            AppLog.w(AppLog.TAG_CAR, "记忆评估跳过：当前模式不可读 trigger=" + trigger);
            return;
        }
        if (current.intValue() == target) {
            state = STATE_IDLE;
            AppLog.d(AppLog.TAG_CAR, "记忆无需写入：当前已是目标模式 " + target);
            return;
        }
        apply(target, current.intValue(), trigger);
    }

    /** UI 手动切换：同样走驻车校验与回读，不依赖记忆开关。 */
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
            return true;
        }
        boolean applied = apply(mode, current.intValue(), "manual");
        if (!applied) {
            return false;
        }
        if (settings.isMemoryEnabled()) {
            settings.setTargetMode(mode);
        }
        return true;
    }

    /**
     * 运行期模式回调：非本应用写入时跟随更新目标值，不写回（SDD 5.4.2 第 2 条）。
     */
    public synchronized void noteExternalModeChange(int mode) {
        if (!isValidMode(mode)) {
            return;
        }
        if (lastWriteAtMs >= 0L && clock.now() - lastWriteAtMs < ECHO_IGNORE_MS) {
            AppLog.d(AppLog.TAG_CAR, "忽略模式回调回声: " + mode);
            return;
        }
        if (settings.getTargetMode() != mode) {
            settings.setTargetMode(mode);
            AppLog.i(AppLog.TAG_CAR, "目标模式跟随手动切换: " + mode);
        }
    }

    /** 重连后解除暂停，等待下次 evaluate。 */
    public synchronized void onReconnect() {
        state = settings.isMemoryEnabled() ? STATE_IDLE : STATE_DISABLED;
        AppLog.i(AppLog.TAG_CAR, "模式记忆恢复可用 state=" + state);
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
                state = settings.isMemoryEnabled() ? STATE_IDLE : STATE_DISABLED;
                AppLog.i(AppLog.TAG_CAR, "模式写入成功: " + before + " -> " + target);
                return true;
            }
            AppLog.w(AppLog.TAG_CAR, "模式回读不一致: target=" + target + " after=" + after
                    + " attempt=" + attempt);
        }
        state = STATE_SUSPENDED;
        AppLog.w(AppLog.TAG_CAR, "模式写入连续失败，暂停至手动操作/重连 trigger=" + trigger);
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
