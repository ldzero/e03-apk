package com.lynkco.e03app.ui;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.lynkco.e03app.R;
import com.lynkco.e03app.car.AdaptApiClient;
import com.lynkco.e03app.car.CarConstants;
import com.lynkco.e03app.car.CarRepository;
import com.lynkco.e03app.car.FuelReader;
import com.lynkco.e03app.core.CoreService;
import com.lynkco.e03app.core.ServiceController;
import com.lynkco.e03app.data.VehicleSnapshot;
import com.lynkco.e03app.util.AppLog;
import com.lynkco.e03app.util.Clock;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/** 主界面局部刷新绑定；页面不可见时停止 UI 定时器与后台刷新。 */
public class MainViewBinder {
    private static final long UI_TICK_MS = 500L;
    private static final long FUEL_POLL_MS = 1000L;

    private final Activity activity;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss", Locale.CHINA);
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
    private final TextView modeEcoButton;
    private final TextView modeComfortButton;
    private final TextView modeSportButton;
    private final TextView carSpeedValue;
    private final TextView carConnectionHint;
    private final TextView serviceStatusText;
    private final TextView serviceToggleButton;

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

    private final Runnable fuelTask = new Runnable() {
        @Override
        public void run() {
            if (!dataStarted) {
                return;
            }
            try {
                fuelReader.refresh();
            } catch (RuntimeException e) {
                AppLog.e(AppLog.TAG_CAR, "油量刷新异常", e);
            }
        }
    };

    private boolean uiStarted;
    private volatile boolean dataStarted;
    private boolean autoStartRequested;
    private ScheduledExecutorService backgroundExecutor;

    public MainViewBinder(Activity activity) {
        this.activity = activity;
        Context context = activity;
        gateway = new AdaptApiClient(context);
        repository = new CarRepository(gateway, Clock.SYSTEM);
        fuelReader = new FuelReader(gateway, Clock.SYSTEM);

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
        modeEcoButton = activity.findViewById(R.id.mode_eco_button);
        modeComfortButton = activity.findViewById(R.id.mode_comfort_button);
        modeSportButton = activity.findViewById(R.id.mode_sport_button);
        carSpeedValue = activity.findViewById(R.id.car_speed_value);
        carConnectionHint = activity.findViewById(R.id.car_connection_hint);
        serviceStatusText = activity.findViewById(R.id.service_status_text);
        serviceToggleButton = activity.findViewById(R.id.service_toggle_button);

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
    }

    public void start() {
        if (uiStarted) {
            return;
        }
        uiStarted = true;
        repository.addListener(vehicleListener);
        if (!autoStartRequested) {
            autoStartRequested = true;
            if (!isCoreServiceRunning()) {
                AppLog.i(AppLog.TAG_UI, "主界面启动核心服务");
                ServiceController.start(activity);
            }
        }
        backgroundExecutor = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, "e03-ui-fuel");
                thread.setDaemon(true);
                return thread;
            }
        });
        backgroundExecutor.scheduleWithFixedDelay(fuelTask, 0L, FUEL_POLL_MS,
                TimeUnit.MILLISECONDS);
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
        stopDataSources();
        ScheduledExecutorService toStop = backgroundExecutor;
        backgroundExecutor = null;
        if (toStop != null) {
            toStop.shutdownNow();
        }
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
        syncDataSources(serviceRunning);

        VehicleSnapshot snapshot = repository.getSnapshot();
        FuelReader.Reading fuel = fuelReader.getReading();
        boolean connected = serviceRunning && dataStarted && snapshot.carConnected;

        updateTopBar(serviceRunning, connected, snapshot);
        updateVehicleCard(connected, snapshot, fuel);
        updateDriveModeCard(connected, snapshot);
        updateServiceCard(serviceRunning);
    }

    private void syncDataSources(boolean serviceRunning) {
        if (serviceRunning && !dataStarted) {
            dataStarted = true;
            repository.start();
            AppLog.i(AppLog.TAG_UI, "核心服务运行，启动车控只读数据源");
        } else if (!serviceRunning && dataStarted) {
            stopDataSources();
            AppLog.i(AppLog.TAG_UI, "核心服务停止，停止车控数据源");
        }
    }

    private void stopDataSources() {
        if (dataStarted) {
            dataStarted = false;
            repository.stop();
        }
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

    private void updateTopBar(boolean serviceRunning, boolean connected, VehicleSnapshot snapshot) {
        setText(topConnectionStatus, activity.getString(
                connected ? R.string.status_connected : R.string.status_disconnected));
        setTextColor(topConnectionStatus, connected ? colorAccent : colorDim);
        setDot(topConnectionDot, connected);

        if (connected && !Float.isNaN(snapshot.speedKph) && snapshot.speedKph >= 0f) {
            setText(topSpeed, activity.getString(R.string.speed_format,
                    Math.round(snapshot.speedKph)));
        } else {
            setText(topSpeed, activity.getString(R.string.label_speed_short));
        }
        setTextColor(topSpeed, connected ? colorInk : colorDim);

        setText(topServiceStatus, activity.getString(
                serviceRunning ? R.string.status_service_running : R.string.status_service_stopped));
        setTextColor(topServiceStatus, serviceRunning ? colorAccent : colorDim);
        setDot(topServiceDot, serviceRunning);
    }

    private void updateVehicleCard(boolean connected, VehicleSnapshot snapshot,
                                   FuelReader.Reading fuel) {
        setText(vehicleConnectionStatus, activity.getString(
                connected ? R.string.status_connected : R.string.status_disconnected));
        setTextColor(vehicleConnectionStatus, connected ? colorAccent : colorDim);
        setText(carPlaceholderSubtitle, activity.getString(connected
                ? R.string.car_placeholder_connected : R.string.car_placeholder_subtitle));

        boolean showFuel = connected && fuel != null && fuel.updatedAtMs > 0L;
        String fuelStatus;
        int statusColor;
        if (!showFuel) {
            fuelStatus = activity.getString(R.string.status_not_connected);
            statusColor = colorDim;
        } else if (fuel.error == null) {
            fuelStatus = activity.getString(R.string.status_live);
            statusColor = colorAccent;
        } else {
            fuelStatus = fuel.error;
            statusColor = colorWarn;
        }
        setText(fuelDataStatus, fuelStatus);
        setTextColor(fuelDataStatus, statusColor);

        boolean hasFuel = showFuel && !Float.isNaN(fuel.fuelL);
        boolean hasRange = showFuel && fuel.rangeKm >= 0;
        boolean hasTank = showFuel && !Float.isNaN(fuel.tankCapacityL);
        boolean hasUpdated = showFuel && fuel.fuelUpdatedAtMs > 0L;

        setText(fuelValue, hasFuel
                ? activity.getString(R.string.fuel_format, fuel.fuelL)
                : activity.getString(R.string.fuel_placeholder));
        setText(rangeValue, hasRange
                ? activity.getString(R.string.range_format, fuel.rangeKm)
                : activity.getString(R.string.range_placeholder));
        setText(tankValue, hasTank
                ? activity.getString(R.string.tank_format, fuel.tankCapacityL)
                : activity.getString(R.string.tank_placeholder));
        setText(dataUpdated, hasUpdated
                ? activity.getString(R.string.data_updated_format,
                        timeFormat.format(new Date(fuel.updatedAtMs)))
                : activity.getString(R.string.data_updated_placeholder));

        setTextColor(fuelValue, hasFuel ? colorInk : colorDim);
        setTextColor(rangeValue, hasRange ? colorInk : colorDim);
        setTextColor(tankValue, hasTank ? colorInk : colorDim);
        setTextColor(dataUpdated, hasUpdated ? colorInk : colorDim);

        int percent = 0;
        if (showFuel && !Float.isNaN(fuel.fuelPercent)) {
            percent = Math.max(0, Math.min(100, Math.round(fuel.fuelPercent)));
        }
        setProgress(fuelProgress, percent);
        setGone(retryButton, true);
    }

    private void updateDriveModeCard(boolean connected, VehicleSnapshot snapshot) {
        int mode = connected ? snapshot.driveMode : CarConstants.MODE_UNKNOWN;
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
        setTextColor(modeCurrentValue, mode != CarConstants.MODE_UNKNOWN
                ? colorAccent : colorDim);

        updateModeButton(modeEcoButton, mode == CarConstants.MODE_ECO);
        updateModeButton(modeComfortButton, mode == CarConstants.MODE_COMFORT);
        updateModeButton(modeSportButton, mode == CarConstants.MODE_SPORT);

        if (connected && !Float.isNaN(snapshot.speedKph) && snapshot.speedKph >= 0f) {
            setText(carSpeedValue, activity.getString(R.string.car_speed_format,
                    Math.round(snapshot.speedKph)));
            setTextColor(carSpeedValue, colorInk);
        } else {
            setText(carSpeedValue, activity.getString(R.string.speed_placeholder));
            setTextColor(carSpeedValue, colorDim);
        }
        setText(carConnectionHint, activity.getString(connected
                ? R.string.hint_car_connected : R.string.hint_car_disconnected));
        setTextColor(carConnectionHint, connected ? colorAccent : colorDim);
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
