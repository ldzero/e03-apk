package com.lynkco.e03app.ui;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.lynkco.e03app.R;
import com.lynkco.e03app.car.AdaptApiClient;
import com.lynkco.e03app.car.CarConstants;
import com.lynkco.e03app.car.CarRepository;
import com.lynkco.e03app.car.DriveLockPolicy;
import com.lynkco.e03app.car.FuelReader;
import com.lynkco.e03app.core.CarSession;
import com.lynkco.e03app.core.CoreService;
import com.lynkco.e03app.core.ServiceController;
import com.lynkco.e03app.data.AppPrefs;
import com.lynkco.e03app.data.Freshness;
import com.lynkco.e03app.data.Settings;
import com.lynkco.e03app.data.VehicleSnapshot;
import com.lynkco.e03app.tpms.TpmsConfigImporter;
import com.lynkco.e03app.tpms.TpmsImportPreview;
import com.lynkco.e03app.tpms.TpmsPairingAudit;
import com.lynkco.e03app.tpms.TpmsPairingController;
import com.lynkco.e03app.util.AppLog;
import com.lynkco.e03app.util.Clock;
import com.lynkco.e03app.widget.TpmsWidgetProvider;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 主界面局部刷新绑定；页面不可见时停止 UI 定时器与后台刷新，统一处理降级/过期状态。 */
public class MainViewBinder {
    public static final int REQUEST_CODE_TPMS_IMPORT = 1001;

    private static final long UI_TICK_MS = 500L;
    private static final String TEXT_NO_DATA = "暂无数据";
    private static final String TEXT_STALE = "数据过期";
    private static final String TEXT_FETCH_FAILED = "读取失败";
    private static final String TEXT_HINT_STALE = "数据过期 · 等待恢复";
    private static final String TEXT_HINT_ERROR = "读取失败 · 可重试";

    private static final int STATE_SERVICE_STOPPED = 0;
    private static final int STATE_DISCONNECTED = 1;
    private static final int STATE_NO_DATA = 2;
    private static final int STATE_STALE = 3;
    private static final int STATE_ERROR = 4;
    private static final int STATE_LIVE = 5;

    private final Activity activity;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss", Locale.CHINA);
    private final Clock clock = Clock.SYSTEM;
    private final CarSession session;
    private final AdaptApiClient gateway;
    private final CarRepository repository;
    private final FuelReader fuelReader;

    private final TextView topConnectionStatus;
    private final View topConnectionDot;
    private final TextView topSpeed;
    private final TextView topServiceStatus;
    private final View topServiceDot;
    private final TextView vehicleConnectionStatus;
    private final TextView carPlaceholderSubtitle;
    private final TextView fuelDataStatus;
    private final TextView retryButton;
    private final ProgressBar fuelProgress;
    private final TextView fuelValue;
    private final TextView rangeValue;
    private final TextView tankValue;
    private final TextView dataUpdated;
    private final TextView modeCurrentValue;
    private final TextView issCurrentValue;
    private final TextView writeResultText;
    private final Switch memorySwitch;
    private final Switch issGuardSwitch;
    private final TextView modeEcoButton;
    private final TextView modeComfortButton;
    private final TextView modeSportButton;
    private final TextView carSpeedValue;
    private final TextView carConnectionHint;
    private final TextView serviceStatusText;
    private final TextView serviceToggleButton;
    private final TextView tankCapacityValue;
    private final TextView tankMinusButton;
    private final TextView tankPlusButton;
    private final Switch tankOverrideSwitch;
    private final View logExportRow;
    private final View quickPairingRow;
    private final TextView pairingSourceValue;
    private final TpmsPairingController pairingController;
    private final LockMaskView lockMaskDriveMode;
    private final LockMaskView lockMaskSettings;
    private final View addWidgetButton;

    private final int colorInk;
    private final int colorDim;
    private final int colorAccent;
    private final int colorWarn;

    private final Runnable loopRunnable = new Runnable() {
        @Override
        public void run() {
            if (!uiStarted) {
                return;
            }
            tick();
            mainHandler.postDelayed(this, UI_TICK_MS);
        }
    };

    private final Runnable refreshRunnable = new Runnable() {
        @Override
        public void run() {
            if (uiStarted) {
                tick();
            }
        }
    };

    private final CarRepository.Listener vehicleListener = new CarRepository.Listener() {
        @Override
        public void onVehicleChanged(VehicleSnapshot snapshot) {
            mainHandler.post(refreshRunnable);
        }
    };

    private boolean uiStarted;
    private boolean autoStartRequested;
    private boolean bindingSwitches;
    private boolean memorySwitchState;
    private boolean issGuardSwitchState;
    private String writeResultMessage;

    public MainViewBinder(Activity activity) {
        this.activity = activity;
        Context context = activity;
        session = CarSession.get(context);
        gateway = session.getGateway();
        repository = session.getRepository();
        fuelReader = session.getFuelReader();

        topConnectionStatus = activity.findViewById(R.id.top_connection_status);
        topConnectionDot = activity.findViewById(R.id.top_connection_dot);
        topSpeed = activity.findViewById(R.id.top_speed);
        topServiceStatus = activity.findViewById(R.id.top_service_status);
        topServiceDot = activity.findViewById(R.id.top_service_dot);
        vehicleConnectionStatus = activity.findViewById(R.id.vehicle_connection_status);
        carPlaceholderSubtitle = activity.findViewById(R.id.car_placeholder_subtitle);
        fuelDataStatus = activity.findViewById(R.id.fuel_data_status);
        retryButton = activity.findViewById(R.id.retry_button);
        fuelProgress = activity.findViewById(R.id.fuel_progress);
        fuelValue = activity.findViewById(R.id.fuel_value);
        rangeValue = activity.findViewById(R.id.range_value);
        tankValue = activity.findViewById(R.id.tank_value);
        dataUpdated = activity.findViewById(R.id.data_updated);
        modeCurrentValue = activity.findViewById(R.id.mode_current_value);
        issCurrentValue = activity.findViewById(R.id.iss_current_value);
        writeResultText = activity.findViewById(R.id.write_result_text);
        memorySwitch = activity.findViewById(R.id.memory_switch);
        issGuardSwitch = activity.findViewById(R.id.iss_guard_switch);
        modeEcoButton = activity.findViewById(R.id.mode_eco_button);
        modeComfortButton = activity.findViewById(R.id.mode_comfort_button);
        modeSportButton = activity.findViewById(R.id.mode_sport_button);
        carSpeedValue = activity.findViewById(R.id.car_speed_value);
        carConnectionHint = activity.findViewById(R.id.car_connection_hint);
        serviceStatusText = activity.findViewById(R.id.service_status_text);
        serviceToggleButton = activity.findViewById(R.id.service_toggle_button);
        tankCapacityValue = activity.findViewById(R.id.tank_capacity_value);
        tankMinusButton = activity.findViewById(R.id.tank_minus_button);
        tankPlusButton = activity.findViewById(R.id.tank_plus_button);
        tankOverrideSwitch = activity.findViewById(R.id.tank_override_switch);
        logExportRow = activity.findViewById(R.id.log_export_row);
        quickPairingRow = activity.findViewById(R.id.quick_pairing_row);
        pairingSourceValue = activity.findViewById(R.id.pairing_source_value);
        pairingController = new TpmsPairingController(activity, session.getSettings());
        lockMaskDriveMode = activity.findViewById(R.id.lock_mask_drive_mode);
        lockMaskSettings = activity.findViewById(R.id.lock_mask_settings);
        addWidgetButton = activity.findViewById(R.id.add_widget_button);

        colorInk = context.getColor(R.color.ink);
        colorDim = context.getColor(R.color.dim);
        colorAccent = context.getColor(R.color.accent);
        colorWarn = context.getColor(R.color.warn);

        serviceToggleButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                toggleService();
            }
        });
        retryButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                retryData();
            }
        });
        modeEcoButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                onModeButtonClicked(CarConstants.MODE_ECO);
            }
        });
        modeComfortButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                onModeButtonClicked(CarConstants.MODE_COMFORT);
            }
        });
        modeSportButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                onModeButtonClicked(CarConstants.MODE_SPORT);
            }
        });
        memorySwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (bindingSwitches) {
                    return;
                }
                onMemorySwitchChanged(isChecked);
            }
        });
        issGuardSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (bindingSwitches) {
                    return;
                }
                onIssGuardSwitchChanged(isChecked);
            }
        });
        tankMinusButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                onTankStep(-1);
            }
        });
        tankPlusButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                onTankStep(1);
            }
        });
        tankOverrideSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                if (bindingSwitches) {
                    return;
                }
                onTankOverrideChanged(isChecked);
            }
        });
        if (logExportRow != null) {
            logExportRow.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    exportLogs();
                }
            });
        }
        if (quickPairingRow != null) {
            quickPairingRow.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    openTpmsImportPicker();
                }
            });
        }
        if (addWidgetButton != null) {
            addWidgetButton.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    requestAddHomeWidget();
                }
            });
        }
    }

    public void start() {
        if (uiStarted) {
            return;
        }
        uiStarted = true;
        memorySwitchState = session.getSettings().isRestoreLastDriveMode();
        issGuardSwitchState = session.getSettings().isIssGuardEnabled();
        repository.addListener(vehicleListener);
        if (!autoStartRequested) {
            autoStartRequested = true;
            if (!isCoreServiceRunning()) {
                AppLog.i(AppLog.TAG_UI, "主界面启动核心服务");
                ServiceController.start(activity);
            }
        }
        mainHandler.post(loopRunnable);
    }

    public void stop() {
        if (!uiStarted) {
            return;
        }
        uiStarted = false;
        mainHandler.removeCallbacks(loopRunnable);
        mainHandler.removeCallbacks(refreshRunnable);
        repository.removeListener(vehicleListener);
    }

    public void refreshNow() {
        if (uiStarted) {
            tick();
        }
    }

    private void toggleService() {
        if (isCoreServiceRunning()) {
            AppLog.i(AppLog.TAG_UI, "手动停止核心服务");
            ServiceController.stop(activity);
        } else {
            AppLog.i(AppLog.TAG_UI, "手动启动核心服务");
            ServiceController.start(activity);
        }
        mainHandler.postDelayed(refreshRunnable, 300L);
    }

    private void retryData() {
        AppLog.i(AppLog.TAG_UI, "手动重试车控数据");
        if (!isCoreServiceRunning()) {
            ServiceController.start(activity);
        } else {
            repository.retry();
        }
        mainHandler.post(refreshRunnable);
    }

    private void tick() {
        boolean serviceRunning = isCoreServiceRunning();

        VehicleSnapshot snapshot = repository.getSnapshot();
        FuelReader.Reading fuel = fuelReader.getReading();
        boolean connected = serviceRunning && snapshot.carConnected;
        long now = clock.now();
        int state = computeState(serviceRunning, connected, snapshot, fuel, now);

        updateTopBar(serviceRunning, state, snapshot, fuel);
        updateVehicleCard(connected, state, snapshot, fuel);
        updateDriveModeCard(state, snapshot);
        updateLockMasks(snapshot);
        updateServiceCard(serviceRunning);
        updateTankSettings();
        updatePairingSummary();
    }

    /** S2-6 行车锁定：驾驶模式卡与设置卡覆盖 LockMaskView（读取区不遮挡，行车仍可查看）。 */
    private void updateLockMasks(VehicleSnapshot snapshot) {
        DriveLockPolicy.State lock = DriveLockPolicy.resolve(snapshot.speedKph);
        if (lockMaskDriveMode != null) {
            lockMaskDriveMode.applyState(lock);
        }
        if (lockMaskSettings != null) {
            lockMaskSettings.applyState(lock);
        }
    }

    private int computeState(boolean serviceRunning, boolean connected,
                             VehicleSnapshot snapshot, FuelReader.Reading fuel, long now) {
        if (!serviceRunning) {
            return STATE_SERVICE_STOPPED;
        }
        String gatewayError = gateway.getLastError();
        if (!connected) {
            if (gatewayError != null && gatewayError.length() > 0) {
                return STATE_ERROR;
            }
            return STATE_DISCONNECTED;
        }
        if (snapshot.error != null && snapshot.error.length() > 0) {
            return STATE_ERROR;
        }
        if (fuel != null && fuel.error != null && !"未连接".equals(fuel.error)) {
            return STATE_ERROR;
        }
        boolean coreHas = snapshot.hasCoreData();
        boolean fuelHas = hasFuelData(fuel);
        if (!coreHas && !fuelHas) {
            return STATE_NO_DATA;
        }
        boolean coreStale = coreHas && Freshness.isStale(snapshot.updatedAtMs, now);
        boolean fuelStale = fuelHas && Freshness.isStale(fuelTimestamp(fuel), now);
        if (coreStale || fuelStale) {
            return STATE_STALE;
        }
        return STATE_LIVE;
    }

    private static boolean hasFuelData(FuelReader.Reading fuel) {
        if (fuel == null) {
            return false;
        }
        boolean hasValue = !Float.isNaN(fuel.fuelL) || fuel.rangeKm >= 0;
        return hasValue && (fuel.fuelUpdatedAtMs > 0L || fuel.rangeUpdatedAtMs > 0L);
    }

    private static long fuelTimestamp(FuelReader.Reading fuel) {
        if (fuel == null) {
            return 0L;
        }
        return Math.max(fuel.fuelUpdatedAtMs, fuel.rangeUpdatedAtMs);
    }

    private boolean isCoreServiceRunning() {
        ActivityManager manager = (ActivityManager) activity.getSystemService(
                Context.ACTIVITY_SERVICE);
        if (manager == null) {
            return false;
        }
        List<ActivityManager.RunningServiceInfo> services =
                manager.getRunningServices(Integer.MAX_VALUE);
        if (services == null) {
            return false;
        }
        String target = CoreService.class.getName();
        for (ActivityManager.RunningServiceInfo info : services) {
            if (info.service != null && target.equals(info.service.getClassName())) {
                return true;
            }
        }
        return false;
    }

    private void updateTopBar(boolean serviceRunning, int state, VehicleSnapshot snapshot,
                              FuelReader.Reading fuel) {
        int statusRes;
        int statusColor;
        if (state == STATE_LIVE) {
            statusRes = R.string.status_connected;
            statusColor = colorAccent;
        } else if (state == STATE_STALE) {
            statusRes = 0;
            statusColor = colorDim;
        } else if (state == STATE_ERROR) {
            statusRes = 0;
            statusColor = colorWarn;
        } else if (state == STATE_NO_DATA) {
            statusRes = 0;
            statusColor = colorDim;
        } else {
            statusRes = R.string.status_disconnected;
            statusColor = colorDim;
        }
        setText(topConnectionStatus, statusRes != 0
                ? activity.getString(statusRes) : stateText(state));
        setTextColor(topConnectionStatus, statusColor);
        setDot(topConnectionDot, state == STATE_LIVE);

        boolean showSpeed = (state == STATE_LIVE || state == STATE_STALE)
                && !Float.isNaN(snapshot.speedKph) && snapshot.speedKph >= 0f;
        if (showSpeed) {
            setText(topSpeed, activity.getString(R.string.speed_format,
                    Math.round(snapshot.speedKph)));
            setTextColor(topSpeed, state == STATE_LIVE ? colorInk : colorDim);
        } else {
            setText(topSpeed, activity.getString(R.string.label_speed_short));
            setTextColor(topSpeed, colorDim);
        }

        setText(topServiceStatus, activity.getString(
                serviceRunning ? R.string.status_service_running : R.string.status_service_stopped));
        setTextColor(topServiceStatus, serviceRunning ? colorAccent : colorDim);
        setDot(topServiceDot, serviceRunning);
    }

    private void updateVehicleCard(boolean connected, int state,
                                   VehicleSnapshot snapshot, FuelReader.Reading fuel) {
        int stateRes;
        int stateColor;
        if (state == STATE_LIVE) {
            stateRes = R.string.status_connected;
            stateColor = colorAccent;
        } else if (state == STATE_STALE) {
            stateRes = 0;
            stateColor = colorDim;
        } else if (state == STATE_NO_DATA) {
            stateRes = 0;
            stateColor = colorDim;
        } else if (state == STATE_ERROR) {
            stateRes = 0;
            stateColor = colorWarn;
        } else if (state == STATE_SERVICE_STOPPED) {
            stateRes = R.string.status_service_stopped;
            stateColor = colorDim;
        } else {
            stateRes = R.string.status_disconnected;
            stateColor = colorDim;
        }
        setText(vehicleConnectionStatus, stateRes != 0
                ? activity.getString(stateRes) : stateText(state));
        setTextColor(vehicleConnectionStatus, stateColor);
        setText(carPlaceholderSubtitle, activity.getString(connected
                ? R.string.car_placeholder_connected : R.string.car_placeholder_subtitle));

        boolean fuelFresh = fuel != null && fuel.fuelUpdatedAtMs > 0L
                && !Freshness.isStale(fuelTimestamp(fuel), clock.now());
        boolean fuelHas = hasFuelData(fuel);
        String fuelStatus;
        int fuelStatusColor;
        if (state == STATE_LIVE) {
            if (fuelHas && fuelFresh) {
                fuelStatus = activity.getString(R.string.status_live);
                fuelStatusColor = colorAccent;
            } else if (fuelHas) {
                fuelStatus = TEXT_STALE;
                fuelStatusColor = colorDim;
            } else {
                fuelStatus = TEXT_NO_DATA;
                fuelStatusColor = colorDim;
            }
        } else if (state == STATE_STALE) {
            fuelStatus = TEXT_STALE;
            fuelStatusColor = colorDim;
        } else if (state == STATE_NO_DATA) {
            fuelStatus = TEXT_NO_DATA;
            fuelStatusColor = colorDim;
        } else if (state == STATE_ERROR) {
            fuelStatus = TEXT_FETCH_FAILED;
            fuelStatusColor = colorWarn;
        } else {
            fuelStatus = activity.getString(R.string.status_not_connected);
            fuelStatusColor = colorDim;
        }
        setText(fuelDataStatus, fuelStatus);
        setTextColor(fuelDataStatus, fuelStatusColor);

        boolean showFuelValues = (state == STATE_LIVE || state == STATE_STALE)
                && fuel != null && fuel.fuelUpdatedAtMs > 0L;
        boolean normalFuel = state == STATE_LIVE && fuelFresh;
        int valueColor = normalFuel ? colorInk : colorDim;
        boolean hasFuel = showFuelValues && !Float.isNaN(fuel.fuelL);
        boolean hasRange = showFuelValues && fuel.rangeKm >= 0;
        boolean hasTank = showFuelValues && !Float.isNaN(fuel.tankCapacityL);

        setText(fuelValue, hasFuel
                ? activity.getString(R.string.fuel_format, fuel.fuelL)
                : activity.getString(R.string.fuel_placeholder));
        setText(rangeValue, hasRange
                ? activity.getString(R.string.range_format, fuel.rangeKm)
                : activity.getString(R.string.range_placeholder));
        setText(tankValue, hasTank
                ? activity.getString(R.string.tank_format, fuel.tankCapacityL)
                : activity.getString(R.string.tank_placeholder));
        setTextColor(fuelValue, hasFuel ? valueColor : colorDim);
        setTextColor(rangeValue, hasRange ? valueColor : colorDim);
        setTextColor(tankValue, hasTank ? valueColor : colorDim);

        long latest = Math.max(snapshot.updatedAtMs, fuel == null ? 0L : fuel.updatedAtMs);
        if (latest > 0L) {
            setText(dataUpdated, activity.getString(R.string.data_updated_format,
                    timeFormat.format(new Date(latest))));
            setTextColor(dataUpdated, state == STATE_LIVE ? colorInk : colorDim);
        } else {
            setText(dataUpdated, activity.getString(R.string.data_updated_placeholder));
            setTextColor(dataUpdated, colorDim);
        }

        int percent = 0;
        if (normalFuel && !Float.isNaN(fuel.fuelPercent)) {
            percent = Math.max(0, Math.min(100, Math.round(fuel.fuelPercent)));
        }
        setProgress(fuelProgress, percent);
        setGone(retryButton, state == STATE_LIVE);
    }

    private void updateDriveModeCard(int state, VehicleSnapshot snapshot) {
        boolean showCore = state == STATE_LIVE || state == STATE_STALE;
        int mode = showCore ? snapshot.driveMode : CarConstants.MODE_UNKNOWN;
        String modeText;
        if (mode == CarConstants.MODE_ECO) {
            modeText = activity.getString(R.string.mode_economy);
        } else if (mode == CarConstants.MODE_COMFORT) {
            modeText = activity.getString(R.string.mode_comfort);
        } else if (mode == CarConstants.MODE_SPORT) {
            modeText = activity.getString(R.string.mode_sport);
        } else {
            modeText = activity.getString(R.string.mode_unknown);
        }
        setText(modeCurrentValue, modeText);
        boolean modeKnown = mode != CarConstants.MODE_UNKNOWN;
        setTextColor(modeCurrentValue, state == STATE_LIVE && modeKnown ? colorAccent : colorDim);

        boolean live = state == STATE_LIVE;
        updateModeButton(modeEcoButton, live && mode == CarConstants.MODE_ECO);
        updateModeButton(modeComfortButton, live && mode == CarConstants.MODE_COMFORT);
        updateModeButton(modeSportButton, live && mode == CarConstants.MODE_SPORT);

        int iss = showCore ? snapshot.iss : CarConstants.ISS_UNKNOWN;
        String issText;
        if (iss == CarConstants.ISS_ON) {
            issText = activity.getString(R.string.iss_on);
        } else if (iss == CarConstants.ISS_OFF) {
            issText = activity.getString(R.string.iss_off);
        } else {
            issText = activity.getString(R.string.iss_unknown);
        }
        setText(issCurrentValue, issText);
        setTextColor(issCurrentValue,
                live && iss != CarConstants.ISS_UNKNOWN ? colorAccent : colorDim);

        updateSwitch(memorySwitch, memorySwitchState, live);
        updateSwitch(issGuardSwitch, issGuardSwitchState, live);
        String resultText = (live || state == STATE_STALE) && writeResultMessage != null
                ? writeResultMessage : activity.getString(R.string.write_result_placeholder);
        setText(writeResultText, resultText);
        setTextColor(writeResultText, live ? colorInk : colorDim);

        if (showCore && !Float.isNaN(snapshot.speedKph) && snapshot.speedKph >= 0f) {
            setText(carSpeedValue, activity.getString(R.string.car_speed_format,
                    Math.round(snapshot.speedKph)));
            setTextColor(carSpeedValue, live ? colorInk : colorDim);
        } else {
            setText(carSpeedValue, activity.getString(R.string.speed_placeholder));
            setTextColor(carSpeedValue, colorDim);
        }

        if (state == STATE_LIVE) {
            setText(carConnectionHint, activity.getString(R.string.hint_car_connected));
            setTextColor(carConnectionHint, colorAccent);
        } else if (state == STATE_STALE) {
            setText(carConnectionHint, TEXT_HINT_STALE);
            setTextColor(carConnectionHint, colorDim);
        } else if (state == STATE_ERROR) {
            setText(carConnectionHint, TEXT_HINT_ERROR);
            setTextColor(carConnectionHint, colorWarn);
        } else {
            setText(carConnectionHint, activity.getString(R.string.hint_car_disconnected));
            setTextColor(carConnectionHint, colorDim);
        }
    }

    private void onModeButtonClicked(final int mode) {
        VehicleSnapshot snapshot = repository.getSnapshot();
        if (!snapshot.carConnected) {
            writeResultMessage = activity.getString(R.string.write_result_failed);
            return;
        }
        if (DriveLockPolicy.isLocked(snapshot.speedKph)) {
            AppLog.w(AppLog.TAG_UI, "模式切换拒绝：notParked speed=" + snapshot.speedKph);
            Toast.makeText(activity, R.string.toast_park_only, Toast.LENGTH_SHORT).show();
            writeResultMessage = activity.getString(R.string.write_result_failed);
            return;
        }
        AppLog.i(AppLog.TAG_UI, "点击切换驾驶模式: " + mode);
        writeResultMessage = activity.getString(R.string.write_result_pending);
        session.requestModeApply(mode, new CarSession.ModeApplyCallback() {
            @Override
            public void onResult(final int appliedMode, final boolean ok) {
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        handleModeApplyResult(appliedMode, ok);
                    }
                });
            }
        });
    }

    private void handleModeApplyResult(int mode, boolean ok) {
        if (ok) {
            writeResultMessage = activity.getString(R.string.write_result_success, modeName(mode));
            AppLog.i(AppLog.TAG_UI, "驾驶模式切换成功: " + modeName(mode));
        } else {
            writeResultMessage = activity.getString(R.string.write_result_failed);
            AppLog.w(AppLog.TAG_UI, "驾驶模式切换失败: " + mode);
        }
    }

    private void onMemorySwitchChanged(boolean enabled) {
        memorySwitchState = enabled;
        AppLog.i(AppLog.TAG_UI, "恢复上次驾驶模式开关: " + enabled);
        session.setRestoreLastDriveMode(enabled);
        writeResultMessage = null;
    }

    private void onIssGuardSwitchChanged(boolean enabled) {
        issGuardSwitchState = enabled;
        AppLog.i(AppLog.TAG_UI, "启停守护开关: " + enabled);
        session.setIssGuardEnabled(enabled);
        writeResultMessage = null;
    }

    private void updateTankSettings() {
        Settings settings = session.getSettings();
        int capacity = settings.getTankCapacityL();
        setText(tankCapacityValue, activity.getString(
                R.string.tank_capacity_value_format, capacity));
        boolean canMinus = capacity > Settings.TANK_CAPACITY_MIN_L;
        boolean canPlus = capacity < Settings.TANK_CAPACITY_MAX_L;
        if (tankMinusButton != null) {
            tankMinusButton.setEnabled(canMinus);
            tankMinusButton.setAlpha(canMinus ? 1.0f : 0.4f);
        }
        if (tankPlusButton != null) {
            tankPlusButton.setEnabled(canPlus);
            tankPlusButton.setAlpha(canPlus ? 1.0f : 0.4f);
        }
        updateSwitch(tankOverrideSwitch, settings.isTankCapacityOverride(), true);
    }

    private void onTankStep(int delta) {
        int current = session.getSettings().getTankCapacityL();
        int next = current + delta;
        if (next < Settings.TANK_CAPACITY_MIN_L || next > Settings.TANK_CAPACITY_MAX_L) {
            return;
        }
        AppLog.i(AppLog.TAG_UI, "油箱标定调整: " + current + " -> " + next);
        session.setTankCapacityL(next);
        setText(tankCapacityValue, activity.getString(
                R.string.tank_capacity_value_format, next));
        writeResultMessage = null;
    }

    private void onTankOverrideChanged(boolean enabled) {
        AppLog.i(AppLog.TAG_UI, "油箱标定覆盖开关: " + enabled);
        session.setTankCapacityOverride(enabled);
        writeResultMessage = null;
    }

    /** S0-4 日志导出入口：后台线程调用 AppLog.export()，主线程 Toast 展示导出路径或失败原因。 */
    private void exportLogs() {
        AppLog.i(AppLog.TAG_UI, "手动导出日志");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final File exported = AppLog.export();
                final String error = AppLog.getLastError();
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (activity.isFinishing()) {
                            return;
                        }
                        String message;
                        if (exported != null) {
                            String path = exported.getAbsolutePath();
                            message = activity.getString(R.string.toast_log_exported, path);
                            AppLog.i(AppLog.TAG_UI, "日志导出成功: " + path);
                        } else {
                            String reason = error == null || error.length() == 0
                                    ? "未知错误" : error;
                            message = activity.getString(R.string.toast_log_export_failed, reason);
                            AppLog.w(AppLog.TAG_UI, "日志导出失败: " + reason);
                        }
                        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }, "e03-log-export").start();
    }

    /** 展示 TPMS 配对来源与已绑定轮数（none 或未绑定显示“来源：未配对”）。 */
    private void updatePairingSummary() {
        if (pairingSourceValue == null) {
            return;
        }
        Settings settings = session.getSettings();
        String source = settings.getTpmsPairingSource();
        int count = settings.getAllTpmsMacs().size();
        String text;
        if (AppPrefs.SOURCE_NONE.equals(source) || count == 0) {
            text = activity.getString(R.string.pairing_source);
        } else {
            String sourceLabel = AppPrefs.SOURCE_QUICK.equals(source)
                    ? activity.getString(R.string.pairing_source_quick)
                    : activity.getString(R.string.pairing_source_manual);
            text = activity.getString(R.string.pairing_source_format, sourceLabel, count);
        }
        setText(pairingSourceValue, text);
    }

    /** 快速配对入口：锁定（非驻车）时拒绝，驻车时打开系统文件选择（无新权限）。 */
    private void openTpmsImportPicker() {
        VehicleSnapshot snapshot = repository.getSnapshot();
        DriveLockPolicy.State lock = DriveLockPolicy.resolve(snapshot.speedKph);
        if (lock.locked) {
            Toast.makeText(activity, lock.title + "，" + lock.subtitle,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain"});
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        AppLog.i(AppLog.TAG_TPMS, "打开快速配置文件选择");
        activity.startActivityForResult(intent, REQUEST_CODE_TPMS_IMPORT);
    }

    /** Activity 回调入口：读取并校验所选配置 URI。 */
    public void importTpmsConfig(Uri uri) {
        if (uri == null) {
            return;
        }
        pairingController.importConfig(uri.toString(), new TpmsPairingController.ImportCallback() {
            @Override
            public void onPreview(final TpmsImportPreview preview) {
                if (activity.isFinishing()) {
                    return;
                }
                showTpmsPreviewDialog(preview);
            }

            @Override
            public void onRejected(String reason) {
                if (activity.isFinishing()) {
                    return;
                }
                Toast.makeText(activity, reason, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void showTpmsPreviewDialog(final TpmsImportPreview preview) {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.title_tpms_preview)
                .setMessage(buildPreviewMessage(preview))
                .setPositiveButton(R.string.action_apply, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        confirmTpmsImport(preview);
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private String buildPreviewMessage(TpmsImportPreview preview) {
        StringBuilder builder = new StringBuilder();
        for (TpmsImportPreview.Row row : preview.rows) {
            builder.append(row.positionLabel).append(' ').append(row.displayName)
                    .append('\n').append(row.mac).append(" · ").append(row.protocol);
            if (row.protocolFallback) {
                builder.append("（未知协议，已回退）");
            }
            builder.append("\n\n");
        }
        for (String warning : preview.warnings) {
            builder.append("注意：").append(warning).append('\n');
        }
        return builder.toString().trim();
    }

    private void confirmTpmsImport(final TpmsImportPreview preview) {
        final Float speedKph = repository.getSnapshot().speedKph;
        DriveLockPolicy.State lock = DriveLockPolicy.resolve(speedKph);
        if (lock.locked) {
            Toast.makeText(activity, lock.title + "，" + lock.subtitle,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        pairingController.confirmImport(preview, speedKph,
                new TpmsPairingController.ConfirmCallback() {
                    @Override
                    public void onResult(TpmsPairingAudit audit) {
                        if (activity.isFinishing()) {
                            return;
                        }
                        if (audit.accepted) {
                            Toast.makeText(activity, activity.getString(
                                    R.string.toast_pairing_applied, preview.rows.size()),
                                    Toast.LENGTH_LONG).show();
                        } else if (TpmsConfigImporter.ERR_NOT_PARKED.equals(audit.reasonCode)) {
                            Toast.makeText(activity, R.string.toast_pairing_not_parked,
                                    Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(activity, R.string.toast_pairing_storage_failed,
                                    Toast.LENGTH_LONG).show();
                        }
                        updatePairingSummary();
                    }
                });
    }

    /** S3-6 重装/清数据后的小工具引导：优先请求桌面固定（API 26+），不支持则提示手动添加路径。 */
    private void requestAddHomeWidget() {
        AppWidgetManager manager = AppWidgetManager.getInstance(activity);
        ComponentName provider = new ComponentName(activity, TpmsWidgetProvider.class);
        boolean pinSupported = false;
        boolean requested = false;
        try {
            pinSupported = manager.isRequestPinAppWidgetSupported();
            if (pinSupported) {
                requested = manager.requestPinAppWidget(provider, null, null);
            }
        } catch (RuntimeException e) {
            AppLog.w(AppLog.TAG_WIDGET, "请求固定小工具失败: " + e.getClass().getSimpleName());
        }
        if (requested) {
            Toast.makeText(activity, R.string.toast_widget_pin_requested,
                    Toast.LENGTH_LONG).show();
        } else {
            // 车机 XCLauncher3 未实现 requestPinAppWidget：弹出车机实际添加入口说明
            AppLog.i(AppLog.TAG_WIDGET, "小工具固定不受支持，展示手动添加引导");
            new AlertDialog.Builder(activity)
                    .setTitle(R.string.title_widget_guide)
                    .setMessage(R.string.message_widget_guide)
                    .setPositiveButton(R.string.action_widget_guide_ok, null)
                    .show();
        }
        AppLog.i(AppLog.TAG_WIDGET, "添加桌面小组件请求 pinSupported=" + pinSupported
                + " requested=" + requested);
    }

    private String modeName(int mode) {
        if (mode == CarConstants.MODE_ECO) {
            return activity.getString(R.string.mode_economy);
        }
        if (mode == CarConstants.MODE_COMFORT) {
            return activity.getString(R.string.mode_comfort);
        }
        if (mode == CarConstants.MODE_SPORT) {
            return activity.getString(R.string.mode_sport);
        }
        return activity.getString(R.string.mode_unknown);
    }

    private void updateSwitch(Switch view, boolean checked, boolean enabled) {
        if (view == null) {
            return;
        }
        if (view.isEnabled() != enabled) {
            view.setEnabled(enabled);
        }
        if (view.isChecked() != checked) {
            bindingSwitches = true;
            try {
                view.setChecked(checked);
            } finally {
                bindingSwitches = false;
            }
        }
    }

    private void updateModeButton(TextView button, boolean active) {
        button.setBackgroundResource(active
                ? R.drawable.bg_nav_item_active : R.drawable.bg_surface_box);
        setTextColor(button, active ? colorAccent : colorDim);
    }

    private void updateServiceCard(boolean serviceRunning) {
        setText(serviceStatusText, activity.getString(serviceRunning
                ? R.string.service_status_running : R.string.service_status_stopped));
        setTextColor(serviceStatusText, serviceRunning ? colorAccent : colorDim);
        setText(serviceToggleButton, activity.getString(serviceRunning
                ? R.string.action_stop_service : R.string.action_start_service));
        setTextColor(serviceToggleButton, serviceRunning ? colorWarn : colorAccent);
    }

    private String stateText(int state) {
        if (state == STATE_STALE) {
            return TEXT_STALE;
        }
        if (state == STATE_ERROR) {
            return TEXT_FETCH_FAILED;
        }
        if (state == STATE_NO_DATA) {
            return TEXT_NO_DATA;
        }
        return "";
    }

    private void setDot(View dot, boolean active) {
        dot.setBackgroundResource(active ? R.drawable.bg_dot_accent : R.drawable.bg_dot_muted);
    }

    private void setText(TextView view, CharSequence value) {
        if (view == null) {
            return;
        }
        CharSequence current = view.getText();
        if (current == null || !current.toString().equals(value.toString())) {
            view.setText(value);
        }
    }

    private void setTextColor(TextView view, int color) {
        if (view != null && view.getCurrentTextColor() != color) {
            view.setTextColor(color);
        }
    }

    private void setProgress(ProgressBar view, int progress) {
        if (view != null && view.getProgress() != progress) {
            view.setProgress(progress);
        }
    }

    private void setGone(View view, boolean gone) {
        if (view == null) {
            return;
        }
        int want = gone ? View.GONE : View.VISIBLE;
        if (view.getVisibility() != want) {
            view.setVisibility(want);
        }
    }
}
