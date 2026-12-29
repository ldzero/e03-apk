package com.lynkco.e03probe;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * E03 探针 v2 主界面：只读探测 + 受控写入实测 + 后台启动/保活/后台弹窗验证。
 *
 * 默认只读；只有 WriteProbe 的写入实测会真实写车控，且必须经界面确认弹窗
 * 或 ADB 显式 e03_confirm=YES 才会执行，不进入「一键全部探测」。
 * 不联网、不写 BLE 特征值/CCCD、不请求按键拦截、不修改系统设置（电池白名单为跳系统弹窗由用户手动允许）。
 *
 * 注意：全文件不使用 Java 8 lambda，避免 dx 产出 invokedynamic（Android 10 运行时不支持）。
 */
public class MainActivity extends Activity {
    private static final int REQ_PERMISSIONS = 1001;

    private interface ProbeAction {
        String run();
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ProbeLog log = new ProbeLog();

    private TextView tvEnv, tvAdapt, tvBle, tvGatt, tvHold, tvAlert, tvLog;
    private TextView tvLoad, tvFlow, tvReconn, tvKeep, tvWindow, tvRaw, tvVoice, tvCluster;
    private TextView tvWrite, tvBoot, tvDim, tvMap, tvVehInfo, tvFuel, tvOverlay, tvTrigger;
    private EditText etMacs, etServiceUuid, etCharUuid, etOverlayCoords, etOverlayInsets, etOverlayWhitelist;
    private Runnable overlayTick;
    private CheckBox cbReadChar, cbAutoConnect;
    private Button btnBleScan, btnLoad, btnGatt, btnHold, btnFlow, btnReconn, btnVoiceListen, btnAll;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        log.attach(this, tvLog);
        refreshEnv();
        requestNeededPermissions();
        log.i("APP", "E03 探针 v9 启动，Android " + Build.VERSION.RELEASE
                + " (API " + Build.VERSION.SDK_INT + ")"
                + "，机型=" + Build.MANUFACTURER + " " + Build.MODEL
                + "，Build=" + Build.ID);
        log.i("APP", "报告路径=" + log.reportPath() + "，摘要路径=" + log.summaryPath());
        log.i("APP", "v9 新增：自启动触发通道（NotificationListener / AccessibilityService / JobScheduler persisted job），绕过被 AppPolicy 拦截的 BOOT_COMPLETED");
        refreshOverlayStatus();
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    /** ADB 参数直传：bash debug-adb.sh probe --es e03_action <action> [ext...] */
    private void handleIntent(final Intent intent) {
        if (intent == null) return;
        final String action = intent.getStringExtra("e03_action");
        if (action == null || action.isEmpty()) return;
        String macs = intent.getStringExtra("e03_macs");
        String su = intent.getStringExtra("e03_service_uuid");
        String cu = intent.getStringExtra("e03_char_uuid");
        if (macs != null) etMacs.setText(macs);
        if (su != null) etServiceUuid.setText(su);
        if (cu != null) etCharUuid.setText(cu);
        log.i("APP", "收到 ADB 触发指令 e03_action=" + action);
        main.post(new Runnable() {
            @Override public void run() {
                if ("voice_listen".equals(action)) {
                    int repeat = intent.getIntExtra("e03_repeat", 1);
                    if (repeat < 1) repeat = 1;
                    if (repeat > 6) repeat = 6;
                    log.i("APP", "连续语音广播监听 " + repeat + " 轮 × 30s");
                    for (int i = 0; i < repeat; i++) btnVoiceListen.performClick();
                } else if ("ble_scan".equals(action)) {
                    btnBleScan.performClick();
                } else if ("scan_detail".equals(action)) {
                    runAsync("BLE/DETAIL", new ProbeAction() {
                        @Override public String run() {
                            Map<String, String> found = BleProbe.scanDetailed(MainActivity.this, log, 15_000);
                            StringBuilder sb = new StringBuilder("详细扫描到 " + found.size() + " 个设备：\n");
                            for (Map.Entry<String, String> e : found.entrySet()) {
                                sb.append(e.getKey()).append(" ").append(e.getValue()).append('\n');
                            }
                            return sb.toString();
                        }
                    }, tvBle);
                } else if ("gatt".equals(action)) {
                    btnGatt.performClick();
                } else if ("gatt_auto".equals(action)) {
                    runAsync("GATT/AUTO", new ProbeAction() {
                        @Override public String run() {
                            return BleProbe.probeGatt(MainActivity.this, log, parseMacs(),
                                    etServiceUuid.getText().toString().trim(),
                                    etCharUuid.getText().toString().trim(),
                                    cbReadChar.isChecked(), true);
                        }
                    }, tvGatt);
                } else if ("other_devices".equals(action)) {
                    btnBleScan.performClick();
                    btnLoad.performClick();
                    btnGatt.performClick();
                    btnHold.performClick();
                    btnFlow.performClick();
                    btnReconn.performClick();
                } else if ("drive_watch".equals(action)) {
                    final long secs = Math.max(10, Math.min(180, intent.getIntExtra("e03_seconds", 60)));
                    runAsync("DRIVE_WATCH", new ProbeAction() {
                        @Override public String run() {
                            return AdaptApiProbe.watchDriveMode(MainActivity.this, log, secs * 1000L);
                        }
                    }, tvAdapt);
                } else if ("write_surface".equals(action)) {
                    runAsync("WRITE/SURFACE", new ProbeAction() {
                        @Override public String run() {
                            return WriteProbe.inspectWriteSurface(MainActivity.this, log);
                        }
                    }, tvWrite);
                } else if ("write_drive".equals(action)) {
                    if (!confirmed(intent)) {
                        record("WRITE/DRIVE", tvWrite, "拒绝执行：缺少 e03_confirm=YES（驾驶模式写入会真实切换模式）");
                        return;
                    }
                    final int target = intent.getIntExtra("e03_target", -1);
                    runAsync("WRITE/DRIVE", new ProbeAction() {
                        @Override public String run() {
                            return WriteProbe.writeDriveModeTest(MainActivity.this, log, target);
                        }
                    }, tvWrite);
                } else if ("write_iss".equals(action)) {
                    if (!confirmed(intent)) {
                        record("WRITE/ISS", tvWrite, "拒绝执行：缺少 e03_confirm=YES（启停关闭写入）");
                        return;
                    }
                    runAsync("WRITE/ISS", new ProbeAction() {
                        @Override public String run() {
                            return WriteProbe.writeIssOffTest(MainActivity.this, log);
                        }
                    }, tvWrite);
                } else if ("iss_guard".equals(action)) {
                    if (!confirmed(intent)) {
                        record("WRITE/ISS_GUARD", tvWrite, "拒绝执行：缺少 e03_confirm=YES（启停守护会写回 0）");
                        return;
                    }
                    final int secs = Math.max(10, Math.min(180, intent.getIntExtra("e03_seconds", 60)));
                    runAsync("WRITE/ISS_GUARD", new ProbeAction() {
                        @Override public String run() {
                            return WriteProbe.issGuardTest(MainActivity.this, log, secs);
                        }
                    }, tvWrite);
                } else if ("window_semantics".equals(action)) {
                    final int secs = Math.max(10, Math.min(180, intent.getIntExtra("e03_seconds", 60)));
                    runAsync("WRITE/WIN_SEM", new ProbeAction() {
                        @Override public String run() {
                            return WriteProbe.windowSemanticsWatch(MainActivity.this, log, secs);
                        }
                    }, tvWrite);
                } else if ("window_write".equals(action)) {
                    final int percent = Math.max(0, Math.min(100, intent.getIntExtra("e03_percent", 0)));
                    final int zone = intent.getIntExtra("e03_zone", WriteProbe.DEFAULT_WINDOW_ZONE);
                    final boolean dryRun = "YES".equalsIgnoreCase(intent.getStringExtra("e03_dry_run"));
                    if (!dryRun && !confirmed(intent)) {
                        record("WRITE/WINDOW", tvWrite, "拒绝执行：缺少 e03_confirm=YES（车窗写入会真实移动车窗，有夹伤风险）");
                        return;
                    }
                    runAsync("WRITE/WINDOW", new ProbeAction() {
                        @Override public String run() {
                            return WriteProbe.windowWriteTest(MainActivity.this, log, percent, zone, dryRun);
                        }
                    }, tvWrite);
                } else if ("bg_alert".equals(action)) {
                    final int delay = Math.max(1, Math.min(60, intent.getIntExtra("e03_seconds", 10)));
                    record("BOOT/BG_ALERT", tvBoot, startBgAlert(delay));
                } else if ("boot_status".equals(action)) {
                    runAsync("BOOT/STATUS", new ProbeAction() {
                        @Override public String run() {
                            return KeepAliveProbe.bootStatus(MainActivity.this, log);
                        }
                    }, tvBoot);
                } else if ("dim_inspect".equals(action)) {
                    runAsync("DIM", new ProbeAction() {
                        @Override public String run() {
                            return DimProbe.inspect(MainActivity.this, log);
                        }
                    }, tvDim);
                } else if ("dim_observe".equals(action)) {
                    final int secs = Math.max(10, Math.min(180, intent.getIntExtra("e03_seconds", 60)));
                    runAsync("DIM/CB", new ProbeAction() {
                        @Override public String run() {
                            return DimProbe.observe(MainActivity.this, log, secs);
                        }
                    }, tvDim);
                } else if ("map_inspect".equals(action)) {
                    runAsync("MAP", new ProbeAction() {
                        @Override public String run() {
                            return MapProbe.inspect(MainActivity.this, log);
                        }
                    }, tvMap);
                } else if ("vehicle_info".equals(action)) {
                    runAsync("VEH/INFO", new ProbeAction() {
                        @Override public String run() {
                            return VehicleInfoProbe.read(MainActivity.this, log, 0);
                        }
                    }, tvVehInfo);
                } else if ("vehicle_watch".equals(action)) {
                    final int secs = Math.max(5, Math.min(120, intent.getIntExtra("e03_seconds", 15)));
                    runAsync("VEH/INFO", new ProbeAction() {
                        @Override public String run() {
                            return VehicleInfoProbe.read(MainActivity.this, log, secs);
                        }
                    }, tvVehInfo);
                } else if ("fuel_info".equals(action)) {
                    runAsync("FUEL", new ProbeAction() {
                        @Override public String run() {
                            return FuelProbe.inspect(MainActivity.this, log);
                        }
                    }, tvFuel);
                } else if ("overlay_status".equals(action)) {
                    record("OVERLAY", tvOverlay, OverlayProbe.status(MainActivity.this, log));
                } else if ("overlay_start".equals(action)) {
                    OverlayPrefs.setEnabled(MainActivity.this, true);
                    startOverlayService();
                    log.i("OVERLAY", "已请求启动 OverlayService（ADB）");
                    record("OVERLAY", tvOverlay, OverlayProbe.status(MainActivity.this, log));
                } else if ("overlay_stop".equals(action)) {
                    OverlayPrefs.setEnabled(MainActivity.this, false);
                    stopService(new Intent(MainActivity.this, OverlayService.class));
                    log.i("OVERLAY", "已请求停止 OverlayService（ADB）");
                    record("OVERLAY", tvOverlay, OverlayProbe.status(MainActivity.this, log));
                } else if ("overlay_mode".equals(action)) {
                    String m = intent.getStringExtra("e03_mode");
                    int mode = parseOverlayMode(m);
                    OverlayPrefs.setMode(MainActivity.this, mode);
                    if (OverlayService.isRunning()) {
                        Intent oi = new Intent(MainActivity.this, OverlayService.class);
                        oi.putExtra(OverlayService.EXTRA_MODE, mode);
                        startService(oi);
                    }
                    log.i("OVERLAY", "显示模式切换为 " + OverlayController.modeName(mode));
                    record("OVERLAY", tvOverlay, OverlayProbe.status(MainActivity.this, log));
                } else if ("overlay_coords".equals(action)) {
                    String coords = intent.getStringExtra("e03_coords");
                    String insets = intent.getStringExtra("e03_insets");
                    String wl = intent.getStringExtra("e03_whitelist");
                    StringBuilder msg = new StringBuilder();
                    if (coords != null && coords.trim().length() > 0) {
                        String e1 = OverlayPrefs.parseAndSaveCoords(MainActivity.this, coords);
                        msg.append(e1 == null ? "坐标已保存" : ("坐标失败：" + e1)).append('\n');
                    }
                    if (insets != null && insets.trim().length() > 0) {
                        String e2 = OverlayPrefs.parseAndSaveInsets(MainActivity.this, insets);
                        msg.append(e2 == null ? "避让已保存" : ("避让失败：" + e2)).append('\n');
                    }
                    if (wl != null) {
                        OverlayPrefs.setWhitelist(MainActivity.this, wl);
                        msg.append("白名单已保存：").append(wl).append('\n');
                    }
                    if (OverlayService.isRunning()) {
                        Intent oi = new Intent(MainActivity.this, OverlayService.class);
                        oi.putExtra(OverlayService.EXTRA_RELOAD, true);
                        startService(oi);
                    }
                    log.i("OVERLAY", msg.toString());
                    record("OVERLAY", tvOverlay, msg + "\n" + OverlayProbe.status(MainActivity.this, log));
                } else if ("overlay_export".equals(action)) {
                    record("OVERLAY", tvOverlay, OverlayProbe.export(MainActivity.this, log));
                } else if ("boot_trigger_prepare".equals(action)) {
                    BootTrigger.scheduleJob(MainActivity.this);
                    record("TRIGGER/STATUS", tvTrigger, "已调度 JobScheduler persisted job\n" + BootTrigger.status(MainActivity.this));
                } else if ("boot_trigger_status".equals(action)) {
                    record("TRIGGER/STATUS", tvTrigger, BootTrigger.status(MainActivity.this));
                } else if ("boot_trigger_cancel".equals(action)) {
                    BootTrigger.cancelJob(MainActivity.this);
                    record("TRIGGER/STATUS", tvTrigger, "已取消 JobScheduler\n" + BootTrigger.status(MainActivity.this));
                } else if ("boot_trigger_fire".equals(action)) {
                    BootTrigger.onTrigger(MainActivity.this, "manual_adb");
                    record("TRIGGER/STATUS", tvTrigger, "已手动触发 BootTrigger.onTrigger（不重启验证）\n" + BootTrigger.status(MainActivity.this));
                } else if ("all".equals(action)) {
                    btnAll.performClick();
                } else {
                    log.w("APP", "未知 e03_action=" + action);
                }
            }
        });
    }

    private boolean confirmed(Intent intent) {
        return "YES".equalsIgnoreCase(intent.getStringExtra("e03_confirm"));
    }

    private String startBgAlert(int delaySec) {
        try {
            Intent i = new Intent(this, ProbeService.class);
            i.putExtra(ProbeService.EXTRA_BG_ALERT_DELAY_SEC, delaySec);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
            else startService(i);
            log.i("BOOT/BG_ALERT", "已启动后台弹窗测试，" + delaySec + "s 后显示悬浮横幅与通知");
            return "已启动：" + delaySec + " 秒后显示悬浮横幅+通知；请先按 Home 切到后台观察";
        } catch (Throwable t) {
            log.e("BOOT/BG_ALERT", "启动后台弹窗测试失败：" + t);
            return "失败：" + t;
        }
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private void requestNeededPermissions() {
        List<String> need = new ArrayList<String>();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (!need.isEmpty()) {
            requestPermissions(need.toArray(new String[0]), REQ_PERMISSIONS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        refreshEnv();
        log.i("APP", "权限申请结果已返回");
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshEnv();
        refreshOverlayStatus();
        startOverlayTicker();
    }

    @Override
    protected void onPause() {
        if (overlayTick != null) main.removeCallbacks(overlayTick);
        super.onPause();
    }

    private void startOverlayTicker() {
        if (overlayTick == null) {
            overlayTick = new Runnable() {
                @Override public void run() {
                    refreshOverlayStatus();
                    main.postDelayed(this, 2000);
                }
            };
        }
        main.removeCallbacks(overlayTick);
        main.postDelayed(overlayTick, 2000);
    }

    private void refreshOverlayStatus() {
        if (tvOverlay == null) return;
        try {
            tvOverlay.setText(OverlayProbe.statusShort(this));
        } catch (Throwable t) {
            tvOverlay.setText("浮窗状态读取失败：" + t);
        }
        if (tvTrigger != null) {
            try {
                tvTrigger.setText(BootTrigger.statusShort(this));
            } catch (Throwable t) {
                tvTrigger.setText("自启动通道状态读取失败：" + t);
            }
        }
    }

    private void startOverlayService() {
        try {
            Intent i = new Intent(this, OverlayService.class);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
            else startService(i);
        } catch (Throwable t) {
            log.e("OVERLAY", "启动 OverlayService 失败：" + t);
        }
    }

    private int parseOverlayMode(String s) {
        if (s == null) return OverlayPrefs.MODE_OUTLINE;
        String v = s.trim().toLowerCase(java.util.Locale.ROOT);
        if ("opaque".equals(v) || "1".equals(v)) return OverlayPrefs.MODE_OPAQUE;
        if ("calibrate".equals(v) || "calib".equals(v) || "2".equals(v)) return OverlayPrefs.MODE_CALIBRATE;
        return OverlayPrefs.MODE_OUTLINE;
    }

    private void refreshEnv() {
        LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        boolean locOn = lm != null && lm.isLocationEnabled();
        boolean btOn = android.bluetooth.BluetoothAdapter.getDefaultAdapter() != null
                && android.bluetooth.BluetoothAdapter.getDefaultAdapter().isEnabled();
        String s = "定位权限=" + (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED ? "已授" : "未授")
                + " | 定位开关=" + (locOn ? "开" : "关")
                + " | 蓝牙=" + (btOn ? "开" : "关")
                + " | " + AlertProbe.permissionSummary(this);
        if (!locOn) s += "\n注意：Android 10 扫描 BLE 广播必须打开系统定位开关";
        tvEnv.setText(s);
    }

    private void buildUi() {
        int pad = 18;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#10161F"));
        root.setPadding(pad, pad, pad, pad);

        ScrollView scroll = new ScrollView(this);
        final LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(scroll, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        addTitle(col, "E03 探针 v2  ·  只读 + 受控写入实测 + 后台启动/保活/后台弹窗");
        tvEnv = addCard(col, "环境与权限", "检测中...", Color.parseColor("#FFC98A2B"));
        addButton(col, "重新检查环境 / 申请权限", new View.OnClickListener() {
            @Override public void onClick(View v) {
                requestNeededPermissions();
                refreshEnv();
                runAsync("BLE 环境", new ProbeAction() {
                    @Override public String run() {
                        return BleProbe.checkEnvironment(MainActivity.this, log);
                    }
                }, tvBle);
            }
        });

        // 输入区
        TextView cfgTitle = addTitle(col, "传感器配置（仅用于 GATT 探测，只读）");
        cfgTitle.setTextSize(15f);
        etMacs = addInput(col, "4~8 个传感器 MAC，逗号分隔（前 4 个用于并发数据流）");
        etServiceUuid = addInput(col, "Service UUID（可选，例：0000180f-0000-1000-8000-00805f9b34fb）");
        etCharUuid = addInput(col, "Characteristic UUID（并发流/重连探测需要）");
        cbReadChar = new CheckBox(this);
        cbReadChar.setText("读取一次目标特征值（仅 readCharacteristic，不写 CCCD）");
        cbReadChar.setTextColor(Color.parseColor("#D8E2EE"));
        col.addView(cbReadChar, lp(pad / 2, 4));
        cbAutoConnect = new CheckBox(this);
        cbAutoConnect.setText("GATT 使用 autoConnect=true（对照诊断，连接可能等到设备广播才建立）");
        cbAutoConnect.setTextColor(Color.parseColor("#D8E2EE"));
        col.addView(cbAutoConnect, lp(pad / 2, 4));

        // 1：AdaptAPI 只读（含 P0 监听与稳定性采样）
        tvAdapt = addCard(col, "1. 驾驶模式记忆 + 自动关启停（含监听与 10s 稳定性采样）",
                "被动订阅 ICarFunction 值变化；不调用 setFunctionValue", Color.parseColor("#FF2E7D5B"));
        addButton(col, "运行 AdaptAPI 只读探测（约 18s）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("ADAPT", new ProbeAction() {
                    @Override public String run() {
                        return AdaptApiProbe.run(MainActivity.this, log);
                    }
                }, tvAdapt);
            }
        });

        addButton(col, "驾驶模式定向监听 60s（期间切换模式观察回调/轮询）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("DRIVE_WATCH", new ProbeAction() {
                    @Override public String run() {
                        return AdaptApiProbe.watchDriveMode(MainActivity.this, log, 60_000);
                    }
                }, tvAdapt);
            }
        });

        // 2：BLE 环境与扫描 + 蓝牙负载上下文
        tvBle = addCard(col, "2. 低功耗蓝牙环境与广播扫描", "未运行", Color.parseColor("#FF2E7D5B"));
        btnBleScan = addButton(col, "运行 BLE 环境 + 10 秒广播扫描", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("BLE", new ProbeAction() {
                    @Override public String run() {
                        String env = BleProbe.checkEnvironment(MainActivity.this, log);
                        Map<String, String> found = BleProbe.scan(MainActivity.this, log, 10_000);
                        StringBuilder sb = new StringBuilder(env).append("\n扫描到 ").append(found.size())
                                .append(" 个设备：\n");
                        for (Map.Entry<String, String> e : found.entrySet()) {
                            sb.append(e.getKey()).append(" ").append(e.getValue()).append('\n');
                        }
                        return sb.toString();
                    }
                }, tvBle);
            }
        });
        addButton(col, "详细广播扫描 15s（含厂商数据 / ServiceData，识别广播式 TPMS）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("BLE/DETAIL", new ProbeAction() {
                    @Override public String run() {
                        Map<String, String> found = BleProbe.scanDetailed(MainActivity.this, log, 15_000);
                        StringBuilder sb = new StringBuilder("详细扫描到 " + found.size() + " 个设备：\n");
                        for (Map.Entry<String, String> e : found.entrySet()) {
                            sb.append(e.getKey()).append(" ").append(e.getValue()).append('\n');
                        }
                        return sb.toString();
                    }
                }, tvBle);
            }
        });
        tvLoad = addCard(col, "2b. 车机蓝牙负载上下文", "未运行", Color.parseColor("#FF3B7E63"));
        btnLoad = addButton(col, "查看已配对设备与 A2DP/HFP/HID 连接状态", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("LOAD", new ProbeAction() {
                    @Override public String run() {
                        return BleProbe.checkBluetoothLoad(log);
                    }
                }, tvLoad);
            }
        });

        // 3：GATT 逐个
        tvGatt = addCard(col, "3. GATT 逐个只读连接 / 服务发现", "未运行", Color.parseColor("#FF2E7D5B"));
        btnGatt = addButton(col, "逐个连接（统计成功率与耗时）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("GATT", new ProbeAction() {
                    @Override public String run() {
                        return BleProbe.probeGatt(MainActivity.this, log, parseMacs(),
                                etServiceUuid.getText().toString().trim(),
                                etCharUuid.getText().toString().trim(),
                                cbReadChar.isChecked(), cbAutoConnect.isChecked());
                    }
                }, tvGatt);
            }
        });

        // 4：多路常连容量
        tvHold = addCard(col, "4. GATT 多路常连容量（30 秒）", "未运行", Color.parseColor("#FF2E7D5B"));
        btnHold = addButton(col, "同时连接并保持 30 秒", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("HOLD", new ProbeAction() {
                    @Override public String run() {
                        return BleProbe.holdConnections(MainActivity.this, log, parseMacs(), 30);
                    }
                }, tvHold);
            }
        });

        // 5：P0 并发数据流
        tvFlow = addCard(col, "5. GATT 4 路并发只读数据流（P0）",
                "4 路同时周期 readCharacteristic，统计成功率/延迟/掉线", Color.parseColor("#FF2E7D5B"));
        btnFlow = addButton(col, "4 路并发周期读（8 轮 × 1s）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("FLOW", new ProbeAction() {
                    @Override public String run() {
                        return BleProbe.probeConcurrentDataFlow(MainActivity.this, log, parseMacs(),
                                etServiceUuid.getText().toString().trim(),
                                etCharUuid.getText().toString().trim(), 8, 1000);
                    }
                }, tvFlow);
            }
        });

        // 6：P0 断线重连
        tvReconn = addCard(col, "6. GATT 断线重连（P0）", "首个 MAC 连续建连/断开 5 次", Color.parseColor("#FF2E7D5B"));
        btnReconn = addButton(col, "连续重连 5 次（统计耗时与成功率）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("RECONN", new ProbeAction() {
                    @Override public String run() {
                        List<String> macs = parseMacs();
                        if (macs.isEmpty()) return "请先填写传感器 MAC";
                        return BleProbe.probeReconnect(MainActivity.this, log, macs.get(0),
                                etServiceUuid.getText().toString().trim(),
                                etCharUuid.getText().toString().trim(), 5);
                    }
                }, tvReconn);
            }
        });

        // 7：预警弹窗
        tvAlert = addCard(col, "7. 预警弹窗提醒能力", "未运行", Color.parseColor("#FF2E7D5B"));
        addButton(col, "测试应用内弹窗", new View.OnClickListener() {
            @Override public void onClick(View v) {
                record("ALERT/DIALOG", tvAlert, AlertProbe.showInAppDialog(MainActivity.this, log));
            }
        });
        addButton(col, "测试悬浮预警横幅", new View.OnClickListener() {
            @Override public void onClick(View v) {
                record("ALERT/OVERLAY", tvAlert, AlertProbe.showOverlayBanner(MainActivity.this, log));
                refreshEnv();
            }
        });
        addButton(col, "测试前台服务通知", new View.OnClickListener() {
            @Override public void onClick(View v) {
                record("ALERT/NOTIFY", tvAlert, AlertProbe.showNotification(MainActivity.this, log));
            }
        });

        // 8：P0 开机与保活链路
        tvKeep = addCard(col, "8. 开机与保活链路（P0）", "开机时间 / 电池优化 / 前台服务心跳", Color.parseColor("#FF2E7D5B"));
        addButton(col, "检查保活环境", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("KEEP", new ProbeAction() {
                    @Override public String run() {
                        return KeepAliveProbe.checkEnvironment(MainActivity.this, log);
                    }
                }, tvKeep);
            }
        });
        addButton(col, "监听蓝牙状态广播 25s（期间开关一次蓝牙）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("KEEP/BT", new ProbeAction() {
                    @Override public String run() {
                        return KeepAliveProbe.probeBluetoothBroadcast(MainActivity.this, log, 25);
                    }
                }, tvKeep);
            }
        });
        addButton(col, "启动 5 分钟前台服务保活自测（切后台观察心跳）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                tvKeep.setText(KeepAliveProbe.startForegroundSurvival(MainActivity.this, log, 300));
            }
        });

        // 9：车窗远程控制只读
        tvWindow = addCard(col, "9. 车窗远程控制只读探针",
                "探测 BCM_FUNC_WINDOW_POS 浮点通道与四窗状态；不写 setFunctionValue", Color.parseColor("#FF2E7D5B"));
        addButton(col, "探测车窗功能号与四窗状态", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("WINDOW", new ProbeAction() {
                    @Override public String run() {
                        return VehicleDataProbe.probeWindows(MainActivity.this, log);
                    }
                }, tvWindow);
            }
        });

        // 10：车辆运行状态原始数据
        tvRaw = addCard(col, "10. 车辆运行状态原始数据",
                "ICarFunction 功能号表 / ISensor 传感器 / car_service 属性通道", Color.parseColor("#FF2E7D5B"));
        addButton(col, "采集原始信号值表与传感器监听", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("RAW", new ProbeAction() {
                    @Override public String run() {
                        return VehicleDataProbe.probeRawSignals(MainActivity.this, log);
                    }
                }, tvRaw);
            }
        });

        // 11：语音助手
        tvVoice = addCard(col, "11. 语音助手探针（被动监听）",
                "不请求按键拦截、不发送唤起广播", Color.parseColor("#FF2E7D5B"));
        addButton(col, "检查语音通道与 OEM 广播接收方", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("VOICE", new ProbeAction() {
                    @Override public String run() {
                        return VoiceProbe.checkEnvironment(MainActivity.this, log);
                    }
                }, tvVoice);
            }
        });
        btnVoiceListen = addButton(col, "监听 OEM 语音广播 30s（请语音唤醒助手）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("VOICE/LISTEN", new ProbeAction() {
                    @Override public String run() {
                        return VoiceProbe.listenOemVoiceKey(MainActivity.this, log, 30);
                    }
                }, tvVoice);
            }
        });

        // 12：仪表 / 副屏交互
        tvCluster = addCard(col, "12. 车机仪表 / 副屏交互探针",
                "DisplayManager 枚举 + createDisplayContext 叠加自测", Color.parseColor("#FF2E7D5B"));
        addButton(col, "枚举物理屏与副屏 WindowManager", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("CLUSTER", new ProbeAction() {
                    @Override public String run() {
                        return ClusterProbe.probeDisplays(MainActivity.this, log);
                    }
                }, tvCluster);
            }
        });
        addButton(col, "在副屏叠加 5 秒测试横幅（需悬浮窗权限）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("CLUSTER/OVERLAY", new ProbeAction() {
                    @Override public String run() {
                        return ClusterProbe.probeOverlay(MainActivity.this, log);
                    }
                }, tvCluster);
            }
        });

        // 13：v2 写入能力面与受控写入实测
        tvWrite = addCard(col, "13. 写入权限与受控写入实测（v2）",
                "先做只读能力面核查；真实写入必须经确认弹窗，不进入一键全部探测",
                Color.parseColor("#FFB4542E"));
        addButton(col, "只读核查写入能力面（不调用 set*，安全）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("WRITE/SURFACE", new ProbeAction() {
                    @Override public String run() {
                        return WriteProbe.inspectWriteSurface(MainActivity.this, log);
                    }
                }, tvWrite);
            }
        });
        addButton(col, "① 驾驶模式写入实测（切到另一模式→回读→恢复原模式）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                confirmAndRun("确认执行驾驶模式写入实测",
                        "将真实切换一次驾驶模式（切到另一模式后自动恢复原模式），可逆、无物理风险。\n\n"
                                + "用途：判定普通 APK 调用 setFunctionValue 是否被车机服务放行。",
                        new ProbeAction() {
                            @Override public String run() {
                                return WriteProbe.writeDriveModeTest(MainActivity.this, log, -1);
                            }
                        }, tvWrite, "WRITE/DRIVE");
            }
        });
        addButton(col, "② 启停关闭写入实测（写 0 → 回读；原为开启则恢复）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                confirmAndRun("确认执行启停关闭写入实测",
                        "将向车机写入启停=0（关闭）并回读确认；若原状态为开启会自动写回 1 恢复。\n\n"
                                + "已加固：仅走两参 setFunctionValue、写前校验 supported=true。\n"
                                + "用途：判定普通 APK 能否写启停功能号 537002240。",
                        new ProbeAction() {
                            @Override public String run() {
                                return WriteProbe.writeIssOffTest(MainActivity.this, log);
                            }
                        }, tvWrite, "WRITE/ISS");
            }
        });
        addButton(col, "③ 启停防联动守护 60s（读到 1 即写回 0，最多写 3 次）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                confirmAndRun("确认执行启停防联动守护 60s",
                        "60 秒内持续监听启停，一旦读到 1 就写回 0 并回读确认，最多写入 3 次。\n\n"
                                + "已加固：仅两参、写前校验 supported=true。\n"
                                + "请在窗口内切换驾驶模式，验证「自动启停不随模式变化」的纠正机制。",
                        new ProbeAction() {
                            @Override public String run() {
                                return WriteProbe.issGuardTest(MainActivity.this, log, 60);
                            }
                        }, tvWrite, "WRITE/ISS_GUARD");
            }
        });
        addButton(col, "④ 车窗开度语义只读监听 60s（期间语音开关右窗）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("WRITE/WIN_SEM", new ProbeAction() {
                    @Override public String run() {
                        return WriteProbe.windowSemanticsWatch(MainActivity.this, log, 60);
                    }
                }, tvWrite);
            }
        });
        addButton(col, "⑤a 车窗写入预演（dry-run，不下发任何指令）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("WRITE/WINDOW", new ProbeAction() {
                    @Override public String run() {
                        return WriteProbe.windowWriteTest(MainActivity.this, log, 0,
                                WriteProbe.DEFAULT_WINDOW_ZONE, true);
                    }
                }, tvWrite);
            }
        });
        addButton(col, "⑤ 车窗写入实测：仅关右后窗 0%（危险：真实移动车窗，需二次确认）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                confirmTwice("危险操作确认（第 1/2 步）：车窗写入实测",
                        "将向车机下发【仅右后窗（zone=512）】关闭指令（0%），车窗会真实移动，存在夹伤风险且动作不可撤销。\n\n"
                                + "已加固：默认只写单扇，不再四窗同关、不再失败级联逐扇遍历。\n"
                                + "请先执行 ⑤a 预演，确认目标为右后窗。",
                        "最终确认（第 2/2 步）：右后窗将实际移动",
                        "请确认：车辆静止 P 挡、右后窗周围无人手/无宠物/无异物、有人在场目视。\n\n"
                                + "点击「再次确认执行」后立即下发关窗指令。",
                        new ProbeAction() {
                            @Override public String run() {
                                return WriteProbe.windowWriteTest(MainActivity.this, log, 0,
                                        WriteProbe.DEFAULT_WINDOW_ZONE, false);
                            }
                        }, tvWrite, "WRITE/WINDOW");
            }
        });

        // 14：v2 后台启动 / 保活 / 后台弹窗
        tvBoot = addCard(col, "14. 后台启动 / 保活 / 后台弹窗（v2）",
                "开机广播接收器已静态注册；重启后查看 boot-events.txt 与心跳", Color.parseColor("#FF2E7D5B"));
        addButton(col, "检查开机广播与保活环境", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("KEEP", new ProbeAction() {
                    @Override public String run() {
                        return KeepAliveProbe.checkEnvironment(MainActivity.this, log);
                    }
                }, tvBoot);
            }
        });
        addButton(col, "申请电池优化白名单（跳转系统授权弹窗）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                record("BOOT/WHITELIST", tvBoot,
                        KeepAliveProbe.requestIgnoreBatteryOptimization(MainActivity.this, log));
            }
        });
        addButton(col, "查看开机事件与心跳日志（boot-events.txt）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("BOOT/STATUS", new ProbeAction() {
                    @Override public String run() {
                        return KeepAliveProbe.bootStatus(MainActivity.this, log);
                    }
                }, tvBoot);
            }
        });
        addButton(col, "测试后台弹窗：10 秒后悬浮横幅+通知（可先按 Home）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                record("BOOT/BG_ALERT", tvBoot, startBgAlert(10));
            }
        });

        // 15：v3 DIM 仪表数据通道只读探测
        tvDim = addCard(col, "15. DIM 仪表数据通道只读探测（v3）",
                "检测 ECARX DimInteraction 是否可被普通 APK 绑定、导航/媒体/电话/语音通道是否可取；监听回调与方向盘切换。全程只读，不写仪表。",
                Color.parseColor("#FF2E7D5B"));
        addButton(col, "检测 DIM 仪表接口（只读：类可见性 + 绑定 + 各通道是否可取）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("DIM", new ProbeAction() {
                    @Override public String run() {
                        return DimProbe.inspect(MainActivity.this, log);
                    }
                }, tvDim);
            }
        });
        addButton(col, "监听 DIM 回调与方向盘切换 60s（只读；期间按方向盘切换仪表卡片/切歌）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("DIM/CB", new ProbeAction() {
                    @Override public String run() {
                        return DimProbe.observe(MainActivity.this, log, 60);
                    }
                }, tvDim);
            }
        });

        // 16：v3 内置高德与车机能力只读探测
        tvMap = addCard(col, "16. 内置高德与车机能力探测（v3）",
                "版本/签名/系统权限/安装来源/是否引用 ECARX DIM 接口/红绿灯字样线索/ABI/内存/存储/应用商店与 OTA 候选包。全程只读。",
                Color.parseColor("#FF2E7D5B"));
        addButton(col, "探测内置高德版本/签名/权限/是否集成 DIM + 车机 ABI/内存/存储", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("MAP", new ProbeAction() {
                    @Override public String run() {
                        return MapProbe.inspect(MainActivity.this, log);
                    }
                }, tvMap);
            }
        });

        // 17：v4 车辆基础信息只读读取
        tvVehInfo = addCard(col, "17. 车辆基础信息读取（v4，只读）",
                "车速/转速/挡位/水温/续航/总里程/油量/环境温度/EV电量/瞬时与平均油耗；含 ISensor、IVirtualSensor、ITripData、ICarInfo 与标准 CarPropertyManager 通道。全程只读。",
                Color.parseColor("#FF2E7D5B"));
        addButton(col, "读取车辆基础信息（快照：车速/转速/挡位/水温/续航/总里程/油量/油耗）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("VEH/INFO", new ProbeAction() {
                    @Override public String run() {
                        return VehicleInfoProbe.read(MainActivity.this, log, 0);
                    }
                }, tvVehInfo);
            }
        });
        addButton(col, "动态采样 15s（每 500ms 记录变化；可启动发动机/挂挡/踩油门观察）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("VEH/INFO", new ProbeAction() {
                    @Override public String run() {
                        return VehicleInfoProbe.read(MainActivity.this, log, 15);
                    }
                }, tvVehInfo);
            }
        });

        // 18：v5 剩余油量专项探测
        tvFuel = addCard(col, "18. 剩余油量（油箱实际油量）探测（v5，只读）",
                "读取油量原始值、油箱容量、续航、瞬时/平均油耗，给出剩余升数换算候选；并尝试标准 CarPropertyManager 的 FUEL_LEVEL。全程只读。",
                Color.parseColor("#FF2E7D5B"));
        addButton(col, "探测剩余油量（油量原始值/容量/换算升数/续航×油耗估算/CarProperty 兜底）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("FUEL", new ProbeAction() {
                    @Override public String run() {
                        return FuelProbe.inspect(MainActivity.this, log);
                    }
                }, tvFuel);
            }
        });

        // 19：v6 三框浮窗覆盖探针
        tvOverlay = addCard(col, "19. 三框浮窗覆盖探针（v6，2038 覆盖 + 开机自启 + 显隐策略）",
                "H1 三框 2038 覆盖与点击消费；H2/H3/H4 开机广播/自启服务/权限跨重启；H5/H6 仅桌面显示与高德/360 白名单隐藏；坐标可编辑持久化；诊断包导出。只做视觉覆盖，不修改原厂桌面。",
                Color.parseColor("#FF2E7D5B"));
        addButton(col, "① 申请悬浮窗权限（跳系统授权页）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())));
                } catch (Throwable t) {
                    log.e("OVERLAY", "打开悬浮窗授权页失败：" + t);
                }
            }
        });
        addButton(col, "② 显示 ADB 授权命令（appops set SYSTEM_ALERT_WINDOW allow）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                String hint = "adb shell appops set " + getPackageName() + " SYSTEM_ALERT_WINDOW allow";
                log.i("OVERLAY", hint);
                Toast.makeText(MainActivity.this, hint, Toast.LENGTH_LONG).show();
            }
        });
        addButton(col, "③ 启动浮窗（2038 三框覆盖，仅桌面显示）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                OverlayPrefs.setEnabled(MainActivity.this, true);
                startOverlayService();
                log.i("OVERLAY", "已请求启动 OverlayService（自启开关=开）");
                refreshOverlayStatus();
            }
        });
        addButton(col, "④ 停止浮窗并移除（同时关闭开机自启）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                OverlayPrefs.setEnabled(MainActivity.this, false);
                stopService(new Intent(MainActivity.this, OverlayService.class));
                log.i("OVERLAY", "已请求停止 OverlayService（自启开关=关）");
                refreshOverlayStatus();
            }
        });
        addButton(col, "⑤ 切换显示模式：描边 → 不透明底板 → 标定模式（三色+坐标）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                int cur = OverlayPrefs.getMode(MainActivity.this);
                int next = cur == OverlayPrefs.MODE_OUTLINE ? OverlayPrefs.MODE_OPAQUE
                        : (cur == OverlayPrefs.MODE_OPAQUE ? OverlayPrefs.MODE_CALIBRATE : OverlayPrefs.MODE_OUTLINE);
                OverlayPrefs.setMode(MainActivity.this, next);
                if (OverlayService.isRunning()) {
                    Intent oi = new Intent(MainActivity.this, OverlayService.class);
                    oi.putExtra(OverlayService.EXTRA_MODE, next);
                    startService(oi);
                }
                log.i("OVERLAY", "显示模式切换为 " + OverlayController.modeName(next));
                refreshOverlayStatus();
            }
        });
        addButton(col, "⑥ 申请使用情况访问权限（H6 前台包名判定；系统设置页）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
                } catch (Throwable t) {
                    log.e("OVERLAY", "打开使用情况访问设置失败：" + t);
                }
            }
        });
        addButton(col, "⑦ 切换：仅桌面显示（当前 开/关）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean nv = !OverlayPrefs.isOnlyLauncher(MainActivity.this);
                OverlayPrefs.setOnlyLauncher(MainActivity.this, nv);
                log.i("OVERLAY", "仅桌面显示=" + nv);
                if (OverlayService.isRunning()) startService(new Intent(MainActivity.this, OverlayService.class));
                refreshOverlayStatus();
            }
        });
        addButton(col, "⑧ 切换：强制显示（当前 关/开）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean nv = !OverlayPrefs.isForceShow(MainActivity.this);
                OverlayPrefs.setForceShow(MainActivity.this, nv);
                log.i("OVERLAY", "强制显示=" + nv);
                if (OverlayService.isRunning()) startService(new Intent(MainActivity.this, OverlayService.class));
                refreshOverlayStatus();
            }
        });

        etOverlayCoords = addInput(col, "三框坐标：media=x,y,w,h; nav=x,y,w,h; info=x,y,w,h（px）");
        etOverlayCoords.setText(OverlayPrefs.formatCoordsForEdit(OverlayController.effectiveCoords(this)));
        etOverlayInsets = addInput(col, "避让：topInset,bottomInset（px，-1 表示默认 48dp/91dp）");
        etOverlayInsets.setText(OverlayPrefs.formatInsetsForEdit(this));
        etOverlayWhitelist = addInput(col, "隐藏白名单包名（逗号分隔，留空=自动识别高德/360/carlink）");
        etOverlayWhitelist.setText(OverlayPrefs.getWhitelist(this));
        addButton(col, "⑨ 保存坐标/避让/白名单并应用", new View.OnClickListener() {
            @Override public void onClick(View v) {
                String e1 = OverlayPrefs.parseAndSaveCoords(MainActivity.this, etOverlayCoords.getText().toString());
                String e2 = OverlayPrefs.parseAndSaveInsets(MainActivity.this, etOverlayInsets.getText().toString());
                OverlayPrefs.setWhitelist(MainActivity.this, etOverlayWhitelist.getText().toString());
                String err = e1 != null ? e1 : e2;
                if (err != null) {
                    Toast.makeText(MainActivity.this, "保存失败：" + err, Toast.LENGTH_LONG).show();
                    log.e("OVERLAY", "保存坐标/避让失败：" + err);
                } else {
                    if (OverlayService.isRunning()) {
                        Intent oi = new Intent(MainActivity.this, OverlayService.class);
                        oi.putExtra(OverlayService.EXTRA_RELOAD, true);
                        startService(oi);
                    }
                    log.i("OVERLAY", "COORDS_APPLIED " + OverlayController.coordsSummary(MainActivity.this)
                            + " whitelist=" + OverlayPrefs.getWhitelist(MainActivity.this));
                    Toast.makeText(MainActivity.this, "已保存并应用", Toast.LENGTH_SHORT).show();
                    refreshOverlayStatus();
                }
            }
        });
        addButton(col, "⑩ 导出诊断包（E03Probe/summary.txt + logs/）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                String r = OverlayProbe.export(MainActivity.this, log);
                log.i("OVERLAY", r);
                Toast.makeText(MainActivity.this, "已导出到 E03Probe/summary.txt", Toast.LENGTH_LONG).show();
            }
        });

        // v9：自启动触发通道探测
        tvTrigger = addCard(col, "20. 自启动触发通道探测（v9：通知监听 / 无障碍 / JobScheduler）",
                "E03 的 AppPolicyManager 会拦截第三方 BOOT_COMPLETED；本卡片改用系统启动后主动绑定的服务与持久任务作为触发源。授权任一通道并重启后，系统拉起进程会写 TRIGGER 日志并按浮窗自启开关启动 OverlayService。",
                Color.parseColor("#FF8A6D1F"));
        addButton(col, "① 打开通知使用权设置（授权 BootNotificationListener）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                } catch (Throwable t) {
                    log.e("TRIGGER", "打开通知使用权设置失败：" + t);
                }
            }
        });
        addButton(col, "② 打开无障碍设置（启用 BootAccessibilityService）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                } catch (Throwable t) {
                    log.e("TRIGGER", "打开无障碍设置失败：" + t);
                }
            }
        });
        addButton(col, "③ 调度 JobScheduler persisted job（重启后由系统拉起）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                BootTrigger.scheduleJob(MainActivity.this);
                log.i("TRIGGER/JOB", "已调度 jobId=" + BootTrigger.JOB_ID);
                record("TRIGGER/STATUS", tvTrigger, "已调度 JobScheduler persisted job\n" + BootTrigger.status(MainActivity.this));
            }
        });
        addButton(col, "④ 查看自启动通道状态（授权 / Job / 最近触发）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                record("TRIGGER/STATUS", tvTrigger, BootTrigger.status(MainActivity.this));
            }
        });
        addButton(col, "⑤ 手动触发一次（不重启验证浮窗拉起与日志）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                BootTrigger.onTrigger(MainActivity.this, "manual_ui");
                record("TRIGGER/STATUS", tvTrigger, "已手动触发 BootTrigger.onTrigger\n" + BootTrigger.status(MainActivity.this));
            }
        });
        addButton(col, "⑥ 取消 JobScheduler 持久任务", new View.OnClickListener() {
            @Override public void onClick(View v) {
                BootTrigger.cancelJob(MainActivity.this);
                record("TRIGGER/STATUS", tvTrigger, "已取消 JobScheduler\n" + BootTrigger.status(MainActivity.this));
            }
        });

        // 一键全部（不含保活、语音按键监听、DIM 回调监听、浮窗启动与任何真实写入）
        btnAll = addButton(col, "一键全部探测（约 3 分钟，不含保活/语音/DIM回调监听/真实写入）", new View.OnClickListener() {
            @Override public void onClick(View v) {
                runAsync("ALL", new ProbeAction() {
                    @Override public String run() {
                        log.beginRun("一键全部探测");
                        record("ADAPT", tvAdapt, AdaptApiProbe.run(MainActivity.this, log));
                        StringBuilder sb = new StringBuilder(BleProbe.checkEnvironment(MainActivity.this, log));
                        Map<String, String> found = BleProbe.scan(MainActivity.this, log, 10_000);
                        sb.append("\n扫描到 ").append(found.size()).append(" 个设备：\n");
                        for (Map.Entry<String, String> e : found.entrySet()) {
                            sb.append(e.getKey()).append(" ").append(e.getValue()).append('\n');
                        }
                        record("BLE", tvBle, sb.toString());
                        record("LOAD", tvLoad, BleProbe.checkBluetoothLoad(log));
                        String su = etServiceUuid.getText().toString().trim();
                        String cu = etCharUuid.getText().toString().trim();
                        boolean readOnce = cbReadChar.isChecked();
                        record("GATT", tvGatt, BleProbe.probeGatt(MainActivity.this, log, parseMacs(), su, cu, readOnce));
                        record("HOLD", tvHold, BleProbe.holdConnections(MainActivity.this, log, parseMacs(), 30));
                        record("FLOW", tvFlow, BleProbe.probeConcurrentDataFlow(MainActivity.this, log, parseMacs(), su, cu, 8, 1000));
                        record("WINDOW", tvWindow, VehicleDataProbe.probeWindows(MainActivity.this, log));
                        record("RAW", tvRaw, VehicleDataProbe.probeRawSignals(MainActivity.this, log));
                        record("KEEP", tvKeep, KeepAliveProbe.checkEnvironment(MainActivity.this, log));
                        record("VOICE", tvVoice, VoiceProbe.checkEnvironment(MainActivity.this, log));
                        record("CLUSTER", tvCluster, ClusterProbe.probeDisplays(MainActivity.this, log));
                        record("ALERT", tvAlert, AlertProbe.showInAppDialog(MainActivity.this, log) + "\n"
                                + AlertProbe.showNotification(MainActivity.this, log));
                        record("WRITE/SURFACE", tvWrite, WriteProbe.inspectWriteSurface(MainActivity.this, log));
                        record("DIM", tvDim, DimProbe.inspect(MainActivity.this, log));
                        record("MAP", tvMap, MapProbe.inspect(MainActivity.this, log));
                        record("VEH/INFO", tvVehInfo, VehicleInfoProbe.read(MainActivity.this, log, 0));
                        record("FUEL", tvFuel, FuelProbe.inspect(MainActivity.this, log));
                        record("OVERLAY", tvOverlay, OverlayProbe.status(MainActivity.this, log));
                        record("TRIGGER/STATUS", tvTrigger, BootTrigger.status(MainActivity.this));
                        log.i("ALL", "=== ALL_DONE === 报告文件：" + log.reportPath());
                        return "全部只读探测完成（v6：含写入能力面核查、DIM/高德/车辆信息/油量探测与浮窗状态，不含浮窗启动与真实写入）";
                    }
                }, null);
            }
        });

        tvLog = new TextView(this);
        tvLog.setTextColor(Color.parseColor("#AFC2D6"));
        tvLog.setTextSize(12f);
        tvLog.setBackgroundColor(Color.parseColor("#0A0E14"));
        tvLog.setPadding(12, 12, 12, 12);
        col.addView(tvLog, lp(ViewGroup.LayoutParams.MATCH_PARENT, 360));

        addButton(col, "清空日志与报告", new View.OnClickListener() {
            @Override public void onClick(View v) {
                log.clear();
                Toast.makeText(MainActivity.this, "已清空", Toast.LENGTH_SHORT).show();
            }
        });
    }

    /** 二次确认弹窗：用于车窗写入这类高风险操作，任一步取消都不执行。 */
    private void confirmTwice(String title1, String message1, final String title2, final String message2,
                              final ProbeAction action, final TextView target, final String tag) {
        new AlertDialog.Builder(this)
                .setTitle(title1)
                .setMessage(message1)
                .setPositiveButton("继续", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(title2)
                                .setMessage(message2)
                                .setPositiveButton("再次确认执行", new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d2, int w2) {
                                        log.i("APP", "用户二次确认：" + tag);
                                        runAsync(tag, action, target);
                                    }
                                })
                                .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d2, int w2) {
                                        log.w("APP", "用户取消（二次确认）：" + tag);
                                    }
                                })
                                .show();
                    }
                })
                .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        log.w("APP", "用户取消：" + tag);
                    }
                })
                .show();
    }

    /** 写入类操作统一走确认弹窗：取消则只记日志、不执行。 */
    private void confirmAndRun(String title, String message, final ProbeAction action,
                               final TextView target, final String tag) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("确认执行", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        log.i("APP", "用户已确认：" + tag);
                        runAsync(tag, action, target);
                    }
                })
                .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        log.w("APP", "用户取消：" + tag);
                    }
                })
                .show();
    }

    private List<String> parseMacs() {
        String raw = etMacs.getText().toString().trim();
        if (raw.isEmpty()) return new ArrayList<String>();
        List<String> out = new ArrayList<String>();
        for (String part : Arrays.asList(raw.split("[,，\\s]+"))) {
            String mac = part.trim().toUpperCase(java.util.Locale.ROOT);
            if (mac.length() == 17 && mac.indexOf(':') > 0) out.add(mac);
            else if (!mac.isEmpty()) log.w("APP", "忽略非法 MAC：" + mac);
        }
        return out;
    }

    private void runAsync(final String tag, final ProbeAction task, final TextView target) {
        if (target != null) target.setText("运行中...");
        worker.submit(new Runnable() {
            @Override public void run() {
                // ECARX Car.create() 内部会创建 Handler，必须在有 Looper 的线程调用
                if (Looper.myLooper() == null) Looper.prepare();
                try {
                    String result = task.run();
                    if (target != null) postText(target, result);
                    log.writeBlock(tag, result);
                    log.i("APP", tag + " 完成");
                } catch (Throwable t) {
                    log.e("APP", tag + " 异常：" + t);
                    if (target != null) postText(target, "异常：" + t);
                }
            }
        });
    }

    private void postText(final TextView tv, final String text) {
        main.post(new Runnable() {
            @Override public void run() { tv.setText(text); }
        });
    }

    /** 更新卡片并把完整汇总结论同步写入报告与摘要文件。 */
    private void record(String tag, TextView tv, String text) {
        postText(tv, text);
        log.writeBlock(tag, text);
    }

    private LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    private TextView addTitle(LinearLayout col, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#F2F6FB"));
        tv.setTextSize(17f);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setPadding(4, 12, 4, 8);
        col.addView(tv, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    private TextView addCard(LinearLayout col, String title, String body, int borderColor) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(Color.parseColor("#18222F"));
        card.setPadding(14, 12, 14, 12);
        LinearLayout.LayoutParams clp = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = 10;
        col.addView(card, clp);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(Color.parseColor("#EAF2FB"));
        t.setTextSize(15f);
        card.addView(t, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView b = new TextView(this);
        b.setText(body);
        b.setTextColor(Color.parseColor("#B9CADC"));
        b.setTextSize(13f);
        b.setPadding(0, 6, 0, 0);
        card.addView(b, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return b;
    }

    private EditText addInput(LinearLayout col, String hint) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(Color.parseColor("#6F8296"));
        et.setTextColor(Color.parseColor("#EAF2FB"));
        et.setTextSize(13f);
        et.setSingleLine(true);
        et.setBackgroundColor(Color.parseColor("#18222F"));
        et.setPadding(12, 10, 12, 10);
        LinearLayout.LayoutParams p = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = 6;
        col.addView(et, p);
        return et;
    }

    private Button addButton(LinearLayout col, String label, android.view.View.OnClickListener click) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setTextSize(14f);
        btn.setTextColor(Color.WHITE);
        btn.setBackgroundColor(Color.parseColor("#24527A"));
        btn.setAllCaps(false);
        LinearLayout.LayoutParams p = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = 8;
        col.addView(btn, p);
        btn.setOnClickListener(click);
        return btn;
    }
}
