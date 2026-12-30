package com.lynkco.e03app.car;

import com.lynkco.e03app.util.AppLog;
import com.lynkco.e03app.util.Clock;

/**
 * S2-2/S2-9 启停守护状态机（对应 SDD 5.5，ADR-0007）。
 * 仅经济/舒适模式生效：进入经济/舒适、经济↔舒适切换、上电后保持 ISS 关闭（含已为 1 或上电默认 1）；
 * 运动模式关闭窗口且不写 ISS；只写 0、绝不写 1；写前回读确认；写后延时回读；
 * 冷却 2 秒；单轮最多 3 次；连续失败 2 次暂停。
 */
public class IssGuardStateMachine implements IssGuard {
    public static final long WINDOW_MS = 8000L;
    public static final long COOLDOWN_MS = 2000L;
    public static final long DEFAULT_READBACK_DELAY_MS = 1000L;
    public static final int MAX_WRITES_PER_ROUND = 3;
    public static final int MAX_FAILS = 2;

    public static final int STATE_DISABLED = 0;
    public static final int STATE_MONITOR = 1;
    public static final int STATE_WINDOW_OPEN = 2;
    public static final int STATE_INTERVENING = 3;
    public static final int STATE_COOLDOWN = 4;
    public static final int STATE_SUSPENDED = 5;

    private final CarGateway gateway;
    private final Clock clock;
    private final long readbackDelayMs;

    private boolean enabled;
    private int state;
    private long windowUntilMs = -1L;
    private long lastWriteAtMs = -1L;
    private int writesThisRound;
    private int failCount;

    public IssGuardStateMachine(CarGateway gateway, Clock clock) {
        this(gateway, clock, DEFAULT_READBACK_DELAY_MS);
    }

    public IssGuardStateMachine(CarGateway gateway, Clock clock, long readbackDelayMs) {
        if (gateway == null) {
            throw new IllegalArgumentException("gateway == null");
        }
        if (clock == null) {
            throw new IllegalArgumentException("clock == null");
        }
        if (readbackDelayMs < 0L) {
            throw new IllegalArgumentException("readbackDelayMs < 0");
        }
        this.gateway = gateway;
        this.clock = clock;
        this.readbackDelayMs = readbackDelayMs;
        this.state = STATE_DISABLED;
    }

    public int getState() {
        return state;
    }

    public int getWritesThisRound() {
        return writesThisRound;
    }

    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public synchronized void setEnabled(boolean value) {
        this.enabled = value;
        this.writesThisRound = 0;
        this.failCount = 0;
        this.windowUntilMs = -1L;
        this.state = value ? STATE_MONITOR : STATE_DISABLED;
        AppLog.i(AppLog.TAG_CAR, "ISS 守护开关: " + value + " state=" + state);
    }

    /**
     * 驾驶模式变化/上电首次合法模式：仅经济/舒适开 8 秒窗口；若当前 ISS 已为 1 立即按干预流程处理；
     * 运动模式关闭窗口且不写 ISS。
     */
    @Override
    public synchronized void onDriveModeChanged(int mode) {
        if (!enabled) {
            return;
        }
        if (!DriveModeGuard.isValidMode(mode)) {
            AppLog.w(AppLog.TAG_CAR, "ISS 守护忽略非法模式: " + mode);
            return;
        }
        if (mode == CarConstants.MODE_SPORT) {
            windowUntilMs = -1L;
            state = STATE_MONITOR;
            AppLog.i(AppLog.TAG_CAR, "ISS 守护：运动模式不生效，关闭窗口");
            return;
        }
        windowUntilMs = clock.now() + WINDOW_MS;
        writesThisRound = 0;
        failCount = 0;
        state = STATE_WINDOW_OPEN;
        AppLog.i(AppLog.TAG_CAR, "ISS 守护窗口开启 " + WINDOW_MS + "ms mode=" + mode);
        Integer current = safeReadFunction(CarConstants.FUNC_ENGINE_STOP_START);
        if (current != null
                && CarRepository.normalizeIss(current.intValue()) == CarConstants.ISS_ON) {
            AppLog.i(AppLog.TAG_CAR, "ISS 守护：进入经济/舒适时 ISS 已为 1，立即处理");
            onIssChanged(CarConstants.ISS_ON);
        }
    }

    @Override
    public synchronized void onIssChanged(int iss) {
        if (!enabled) {
            return;
        }
        refreshCooldown();
        if (iss == CarConstants.ISS_OFF) {
            AppLog.d(AppLog.TAG_CAR, "ISS 观察到关闭，无需干预");
            return;
        }
        if (iss != CarConstants.ISS_ON) {
            AppLog.w(AppLog.TAG_CAR, "ISS 值非法，忽略: " + iss);
            return;
        }
        if (!isWindowOpen()) {
            AppLog.i(AppLog.TAG_CAR, "窗口外 ISS=1 只记录，不干预");
            return;
        }
        if (state == STATE_SUSPENDED) {
            AppLog.w(AppLog.TAG_CAR, "ISS 守护暂停中，不写回");
            return;
        }
        if (state == STATE_COOLDOWN) {
            AppLog.i(AppLog.TAG_CAR, "ISS 守护冷却中，跳过写回");
            return;
        }
        if (writesThisRound >= MAX_WRITES_PER_ROUND) {
            state = STATE_SUSPENDED;
            AppLog.w(AppLog.TAG_CAR, "ISS 本轮写回已达上限 " + MAX_WRITES_PER_ROUND + "，暂停");
            return;
        }
        intervene();
    }

    @Override
    public boolean isIntervening() {
        return state == STATE_INTERVENING;
    }

    private void intervene() {
        Integer beforeRaw = safeReadFunction(CarConstants.FUNC_ENGINE_STOP_START);
        if (beforeRaw == null
                || CarRepository.normalizeIss(beforeRaw.intValue()) != CarConstants.ISS_ON) {
            AppLog.i(AppLog.TAG_CAR, "ISS 回读不为 1，放弃写回");
            return;
        }
        state = STATE_INTERVENING;
        long start = clock.now();
        boolean accepted = false;
        try {
            accepted = gateway.writeFunction(CarConstants.FUNC_ENGINE_STOP_START,
                    CarConstants.ISS_OFF);
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_CAR, "writeFunction(ISS) 异常: " + e.getClass().getSimpleName());
        }
        sleepQuietly(readbackDelayMs);
        Integer afterRaw = safeReadFunction(CarConstants.FUNC_ENGINE_STOP_START);
        int after = afterRaw == null ? CarConstants.ISS_UNKNOWN
                : CarRepository.normalizeIss(afterRaw.intValue());
        long elapsed = clock.now() - start;
        writesThisRound++;
        AppLog.audit(CarConstants.FUNC_ENGINE_STOP_START, CarConstants.ISS_ON,
                CarConstants.ISS_OFF, accepted, after, elapsed);
        lastWriteAtMs = clock.now();
        if (after == CarConstants.ISS_OFF) {
            failCount = 0;
            state = STATE_COOLDOWN;
            AppLog.i(AppLog.TAG_CAR, "ISS 已写回 0 (" + writesThisRound + "/"
                    + MAX_WRITES_PER_ROUND + ")");
            return;
        }
        failCount++;
        if (failCount >= MAX_FAILS) {
            state = STATE_SUSPENDED;
            AppLog.w(AppLog.TAG_CAR, "ISS 连续写回失败 " + failCount + " 次，暂停至下次模式变化");
        } else {
            state = isWindowOpen() ? STATE_WINDOW_OPEN : STATE_MONITOR;
            AppLog.w(AppLog.TAG_CAR, "ISS 写回失败 failCount=" + failCount + " after=" + after);
        }
    }

    private void refreshCooldown() {
        if (state != STATE_COOLDOWN) {
            return;
        }
        if (lastWriteAtMs >= 0L && clock.now() - lastWriteAtMs >= COOLDOWN_MS) {
            state = isWindowOpen() ? STATE_WINDOW_OPEN : STATE_MONITOR;
        }
    }

    private boolean isWindowOpen() {
        return windowUntilMs >= 0L && clock.now() <= windowUntilMs;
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
