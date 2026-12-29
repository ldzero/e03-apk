package com.lynkco.e03probe;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Build;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 低功耗蓝牙只读探针（API 29 口径）。
 *
 * 只做三件事：
 * 1. 检查 BLE 扫描环境与权限；
 * 2. 扫描并列出周边 BLE 广播；
 * 3. 对指定 MAC 做 GATT 连接 / 服务发现 / 可选单次读特征值，以及 4 路常连容量统计。
 *
 * 严格不调用 writeCharacteristic、setCharacteristicNotification、writeDescriptor(CCCD)。
 */
final class BleProbe {
    private BleProbe() {}

    static String checkEnvironment(Context ctx, ProbeLog log) {
        log.i("BLE", "=== BLE 环境检查 ===");
        StringBuilder sb = new StringBuilder();
        BluetoothManager bm = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = bm == null ? BluetoothAdapter.getDefaultAdapter() : bm.getAdapter();
        if (adapter == null) {
            String s = "无 BluetoothAdapter（车机可能无蓝牙硬件）";
            log.w("BLE", s);
            return s;
        }
        boolean enabled = adapter.isEnabled();
        BluetoothLeScanner scanner = adapter.getBluetoothLeScanner();
        boolean locPerm = ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
        boolean locOn = lm != null && lm.isLocationEnabled();
        boolean btAdmin = ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_ADMIN)
                == PackageManager.PERMISSION_GRANTED;

        log.i("BLE", "蓝牙开关=" + enabled + " 扫描器=" + (scanner != null ? "可用" : "null")
                + " 定位权限=" + locPerm + " 定位开关=" + locOn + " BLUETOOTH_ADMIN=" + btAdmin
                + " SDK=" + Build.VERSION.SDK_INT);

        sb.append("蓝牙开关=").append(enabled ? "开" : "关")
                .append(" | LeScanner=").append(scanner != null ? "可用" : "不可用")
                .append(" | 定位权限=").append(locPerm ? "已授" : "未授")
                .append(" | 定位开关=").append(locOn ? "开" : "关")
                .append(" | BLUETOOTH_ADMIN=").append(btAdmin ? "已授" : "未授");
        if (!enabled || scanner == null || !locPerm || !locOn) {
            sb.append("\n结论：当前不满足 BLE 扫描条件，请先开蓝牙/定位并授予定位权限");
        } else {
            sb.append("\n结论：BLE 扫描前置条件满足，可运行扫描与 GATT 探测");
        }
        return sb.toString();
    }

    /** 扫描 durationMs 毫秒，返回 MAC -> 设备描述 的有序映射。 */
    static Map<String, String> scan(Context ctx, ProbeLog log, long durationMs) {
        log.i("BLE", "=== BLE 广播扫描 " + durationMs + "ms ===");
        Map<String, String> found = Collections.synchronizedMap(new LinkedHashMap<String, String>());
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        BluetoothLeScanner scanner = adapter == null ? null : adapter.getBluetoothLeScanner();
        if (scanner == null) {
            log.w("BLE", "LeScanner 不可用，跳过扫描");
            return found;
        }
        ScanCallback cb = new ScanCallback() {
            @Override
            public void onScanResult(int callbackType, ScanResult result) {
                BluetoothDevice dev = result.getDevice();
                if (dev == null) return;
                String mac = dev.getAddress();
                if (mac == null) return;
                String name = dev.getName();
                String line = (name == null ? "(无名)" : name) + " RSSI=" + result.getRssi();
                String prev = found.put(mac, line);
                if (prev == null) log.i("BLE/SCAN", mac + " " + line);
            }

            @Override
            public void onScanFailed(int errorCode) {
                log.e("BLE/SCAN", "startScan 失败 errorCode=" + errorCode);
            }
        };
        try {
            ScanSettings settings = new ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build();
            scanner.startScan(null, settings, cb);
        } catch (Throwable t) {
            log.e("BLE", "startScan 异常：" + t);
            return found;
        }
        try {
            Thread.sleep(durationMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            try {
                scanner.stopScan(cb);
            } catch (Throwable ignored) {
            }
        }
        log.i("BLE", "扫描结束，发现 " + found.size() + " 个 BLE 设备");
        return found;
    }

    /** 逐个串行做 GATT 连接 + 服务发现 + 可选单次读特征值；只读，不写任何描述符/特征值。 */
    static String probeGatt(Context ctx, ProbeLog log, List<String> macs,
                            String serviceUuid, String charUuid, boolean readChar) {
        return probeGatt(ctx, log, macs, serviceUuid, charUuid, readChar, false);
    }

    /**
     * 逐个 GATT 连接（v2 增加 autoConnect 对照诊断）。
     * autoConnect=true 走系统自动回连（连接可能等到设备广播才建立，超时放宽到 12s），
     * 用于 pending 项：若直连仍超时，用 autoConnect=true 做对照判断是设备侧还是车机栈问题。
     */
    static String probeGatt(Context ctx, ProbeLog log, List<String> macs,
                            String serviceUuid, String charUuid, boolean readChar, boolean autoConnect) {
        log.i("BLE", "=== GATT 逐个只读探测（autoConnect=" + autoConnect
                + "，不写特征值 / 不写 CCCD）===");
        StringBuilder sb = new StringBuilder();
        if (macs.isEmpty()) {
            String s = "未配置传感器 MAC，请先在输入框填写后重试";
            log.w("BLE", s);
            return s;
        }
        int ok = 0;
        long connTimeout = autoConnect ? 12000 : 8000;
        for (String mac : macs) {
            long t0 = SystemClock.elapsedRealtime();
            String result = connectOne(ctx, log, mac, serviceUuid, charUuid, readChar,
                    connTimeout, 6000, autoConnect);
            long ms = SystemClock.elapsedRealtime() - t0;
            if (result.startsWith("OK")) ok++;
            String line = mac + " (" + ms + "ms) " + result;
            log.i("BLE/GATT", line);
            sb.append(line).append('\n');
        }
        sb.insert(0, "逐个连接成功 " + ok + "/" + macs.size() + "（autoConnect=" + autoConnect + "）\n");
        return sb.toString();
    }

    /**
     * v2 详细广播扫描：除名称/RSSI 外，记录 Service UUID、厂商自定义数据（Company ID + hex）、
     * ServiceData 与 TX Power，用于识别广播式 TPMS 传感器（若后装 TPMS 只广播不提供 GATT 连接）。
     */
    static Map<String, String> scanDetailed(Context ctx, ProbeLog log, long durationMs) {
        log.i("BLE/DETAIL", "=== BLE 详细广播扫描 " + durationMs + "ms（含厂商数据/ServiceData）===");
        final Map<String, String> found = Collections.synchronizedMap(new LinkedHashMap<String, String>());
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        BluetoothLeScanner scanner = adapter == null ? null : adapter.getBluetoothLeScanner();
        if (scanner == null) {
            log.w("BLE/DETAIL", "LeScanner 不可用，跳过扫描");
            return found;
        }
        ScanCallback cb = new ScanCallback() {
            @Override
            public void onScanResult(int callbackType, ScanResult result) {
                BluetoothDevice dev = result.getDevice();
                if (dev == null) return;
                String mac = dev.getAddress();
                if (mac == null) return;
                StringBuilder line = new StringBuilder();
                String name = dev.getName();
                line.append(name == null ? "(无名)" : name).append(" RSSI=").append(result.getRssi());
                try {
                    android.bluetooth.le.ScanRecord rec = result.getScanRecord();
                    if (rec != null) {
                        line.append(" TX=").append(rec.getTxPowerLevel());
                        List<android.os.ParcelUuid> uuids = rec.getServiceUuids();
                        if (uuids != null && !uuids.isEmpty()) {
                            line.append(" svc=[");
                            for (int i = 0; i < uuids.size(); i++) {
                                if (i > 0) line.append(',');
                                line.append(uuids.get(i).getUuid().toString());
                            }
                            line.append(']');
                        }
                        android.util.SparseArray<byte[]> mfr = rec.getManufacturerSpecificData();
                        if (mfr != null && mfr.size() > 0) {
                            line.append(" mfr={");
                            for (int i = 0; i < mfr.size(); i++) {
                                if (i > 0) line.append(',');
                                int cid = mfr.keyAt(i);
                                line.append("0x").append(String.format(Locale.ROOT, "%04X", cid))
                                        .append(":").append(hex(mfr.valueAt(i)));
                            }
                            line.append('}');
                        }
                        Map<android.os.ParcelUuid, byte[]> sdata = rec.getServiceData();
                        if (sdata != null && !sdata.isEmpty()) {
                            line.append(" sdata={");
                            boolean first = true;
                            for (Map.Entry<android.os.ParcelUuid, byte[]> e : sdata.entrySet()) {
                                if (!first) line.append(',');
                                first = false;
                                line.append(e.getKey().getUuid().toString()).append(':').append(hex(e.getValue()));
                            }
                            line.append('}');
                        }
                    }
                } catch (Throwable t) {
                    line.append(" (广播数据解析异常:").append(t.getClass().getSimpleName()).append(")");
                }
                String val = line.toString();
                String prev = found.put(mac, val);
                if (prev == null) log.i("BLE/DETAIL", mac + " " + val);
            }

            @Override
            public void onScanFailed(int errorCode) {
                log.e("BLE/DETAIL", "startScan 失败 errorCode=" + errorCode);
            }
        };
        try {
            ScanSettings settings = new ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build();
            scanner.startScan(null, settings, cb);
        } catch (Throwable t) {
            log.e("BLE/DETAIL", "startScan 异常：" + t);
            return found;
        }
        try {
            Thread.sleep(durationMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            try {
                scanner.stopScan(cb);
            } catch (Throwable ignored) {
            }
        }
        log.i("BLE/DETAIL", "详细扫描结束，发现 " + found.size() + " 个 BLE 设备");
        return found;
    }

    /** 同时发起多路连接并保持 holdSeconds 秒，用于判定车机 GATT 常连容量。 */
    static String holdConnections(Context ctx, ProbeLog log, List<String> macs, int holdSeconds) {
        log.i("BLE", "=== GATT 多路常连容量探测，保持 " + holdSeconds + "s（只读）===");
        if (macs.isEmpty()) return "未配置传感器 MAC";
        List<GattSession> sessions = new ArrayList<GattSession>();
        Map<String, Long> connectMs = new LinkedHashMap<String, Long>();
        for (String mac : macs) {
            GattSession s = new GattSession(ctx, log, mac, null, null, false);
            long t0 = SystemClock.elapsedRealtime();
            s.connect(8000);
            connectMs.put(mac, SystemClock.elapsedRealtime() - t0);
            sessions.add(s);
        }
        int peak = 0;
        for (int i = 0; i < holdSeconds; i++) {
            int alive = 0;
            for (GattSession s : sessions) if (s.isConnected()) alive++;
            if (alive > peak) peak = alive;
            log.i("BLE/HOLD", "t=" + i + "s 在线=" + alive + "/" + macs.size());
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        StringBuilder sb = new StringBuilder();
        sb.append("同时在线峰值=").append(peak).append('/').append(macs.size()).append('\n');
        for (GattSession s : sessions) {
            sb.append(s.mac).append(" 建连=").append(connectMs.get(s.mac))
                    .append("ms 末态=").append(s.isConnected() ? "在线" : "断开").append('\n');
            s.close();
        }
        log.i("BLE/HOLD", sb.toString().trim());
        return sb.toString();
    }

    /** 车机蓝牙真实负载：已绑定设备 + 经典蓝牙 profile 连接状态（决定 GATT 可用槽位）。 */
    static String checkBluetoothLoad(ProbeLog log) {
        log.i("BLE", "=== 车机蓝牙负载检查 ===");
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) return "无 BluetoothAdapter";
        StringBuilder sb = new StringBuilder();
        java.util.Set<BluetoothDevice> bonded = adapter.getBondedDevices();
        int n = bonded == null ? 0 : bonded.size();
        sb.append("已配对设备数=").append(n).append('\n');
        if (bonded != null) {
            int i = 0;
            for (BluetoothDevice d : bonded) {
                if (i++ >= 10) break;
                sb.append("  ").append(d.getAddress()).append(" ").append(d.getName()).append('\n');
            }
        }
        // BluetoothProfile 仅公开 HEADSET/A2DP，HID/PBAP 用 Android 协议号字面量
        int[] profiles = new int[]{
                BluetoothProfile.HEADSET, BluetoothProfile.A2DP, 4, 5};
        String[] names = new String[]{"HEADSET/HFP", "A2DP", "HID", "PBAP"};
        for (int i = 0; i < profiles.length; i++) {
            int state;
            try {
                state = adapter.getProfileConnectionState(profiles[i]);
            } catch (Throwable t) {
                state = -99;
            }
            String label = state == BluetoothProfile.STATE_CONNECTED ? "已连接"
                    : state == BluetoothProfile.STATE_CONNECTING ? "连接中"
                    : state == BluetoothProfile.STATE_DISCONNECTED ? "未连接" : "未知(" + state + ")";
            sb.append("  ").append(names[i]).append("=").append(label).append('\n');
        }
        sb.append("说明：A2DP/HFP/HID 已连接会占用车机蓝牙栈资源，GATT 容量需在此负载下评估");
        log.i("BLE", sb.toString());
        return sb.toString();
    }

    /** P0：4 路同时在线 + 周期只读特征值，测真实并发数据流的成功率、延迟与掉线。 */
    static String probeConcurrentDataFlow(Context ctx, ProbeLog log, List<String> macs,
                                          String serviceUuid, String charUuid,
                                          int rounds, long intervalMs) {
        log.i("BLE", "=== GATT 并发数据流探测（只读 readCharacteristic，不写 CCCD）===");
        if (charUuid == null || charUuid.trim().isEmpty()) return "请先填写 Characteristic UUID";
        UUID cu = safeUuid(charUuid);
        if (cu == null) return "Characteristic UUID 格式非法";
        List<GattSession> sessions = new ArrayList<GattSession>();
        for (String mac : macs) {
            if (sessions.size() >= 4) break;
            GattSession s = new GattSession(ctx, log, mac, serviceUuid, charUuid, false);
            String r = s.connect(8000) + s.discover(6000);
            log.i("BLE/FLOW", mac + " " + r);
            if (s.isConnected()) sessions.add(s);
            else s.close();
        }
        if (sessions.isEmpty()) return "并发数据流探测：无设备建连成功";
        int ok = 0, fail = 0;
        long totalMs = 0;
        int[] drops = new int[sessions.size()];
        boolean[] wasOnline = new boolean[sessions.size()];
        for (int i = 0; i < sessions.size(); i++) wasOnline[i] = true;
        for (int round = 1; round <= rounds; round++) {
            for (int i = 0; i < sessions.size(); i++) {
                GattSession s = sessions.get(i);
                boolean online = s.isConnected();
                if (!online) {
                    if (wasOnline[i]) drops[i]++;
                    wasOnline[i] = false;
                    fail++;
                    continue;
                }
                wasOnline[i] = true;
                long t0 = SystemClock.elapsedRealtime();
                String r = s.readOnce(cu, 3000);
                long ms = SystemClock.elapsedRealtime() - t0;
                boolean good = r.startsWith("OK");
                if (good) { ok++; totalMs += ms; } else fail++;
                log.i("BLE/FLOW", "round=" + round + " " + s.mac + " " + r + " (" + ms + "ms)");
            }
            try {
                Thread.sleep(intervalMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        StringBuilder sb = new StringBuilder();
        sb.append("在线设备=").append(sessions.size()).append('/').append(macs.size())
                .append(" 轮次=").append(rounds)
                .append(" 读成功=").append(ok).append(" 失败/超时=").append(fail)
                .append(" 平均读耗时=").append(ok > 0 ? (totalMs / ok) : 0).append("ms\n");
        for (int i = 0; i < sessions.size(); i++) {
            sb.append("  ").append(sessions.get(i).mac)
                    .append(" 掉线=").append(drops[i])
                    .append(" 末态=").append(sessions.get(i).isConnected() ? "在线" : "断开")
                    .append(" MTU=").append(sessions.get(i).mtu).append('\n');
            sessions.get(i).close();
        }
        sb.append("判定：4 路在线且读成功率高 → 可走常连；否则需轮询轮换与重连退避");
        log.i("BLE/FLOW", sb.toString());
        return sb.toString();
    }

    /** P0：单个传感器连续 N 次「建连→发现服务→断开→重连」，统计成功率与耗时。 */
    static String probeReconnect(Context ctx, ProbeLog log, String mac,
                                 String serviceUuid, String charUuid, int times) {
        log.i("BLE", "=== GATT 断线重连探测 " + times + " 次（只读）===");
        if (mac == null || mac.trim().isEmpty()) return "请先填写一个传感器 MAC";
        UUID cu = (charUuid != null && charUuid.trim().length() > 0) ? safeUuid(charUuid) : null;
        int ok = 0;
        long total = 0, worst = 0;
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= times; i++) {
            GattSession s = new GattSession(ctx, log, mac, serviceUuid, charUuid, false);
            long t0 = SystemClock.elapsedRealtime();
            String r = s.connect(8000) + s.discover(6000);
            if (s.isConnected() && cu != null) {
                String read = s.readOnce(cu, 3000);
                r += " | " + read;
            }
            long ms = SystemClock.elapsedRealtime() - t0;
            boolean good = r.startsWith("OK");
            if (good) { ok++; total += ms; if (ms > worst) worst = ms; }
            String line = "  第 " + i + " 次 (" + ms + "ms) " + r;
            sb.append(line).append('\n');
            log.i("BLE/RECONN", line.trim());
            s.close();
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        sb.insert(0, "重连成功 " + ok + "/" + times
                + " 平均=" + (ok > 0 ? total / ok : 0) + "ms 最慢=" + worst + "ms\n");
        return sb.toString();
    }

    private static String connectOne(Context ctx, ProbeLog log, String mac, String serviceUuid,
                                     String charUuid, boolean readChar, long connTimeoutMs,
                                     long discoverTimeoutMs, boolean autoConnect) {
        GattSession s = new GattSession(ctx, log, mac, serviceUuid, charUuid, readChar, autoConnect);
        try {
            return s.connect(connTimeoutMs) + s.discover(discoverTimeoutMs);
        } finally {
            s.close();
        }
    }

    private static final class GattSession {
        final Context ctx;
        final ProbeLog log;
        final String mac;
        final String serviceUuid;
        final String charUuid;
        final boolean readChar;
        final boolean autoConnect;
        BluetoothGatt gatt;
        volatile boolean connected;
        CountDownLatch connLatch;
        CountDownLatch discoverLatch;
        CountDownLatch readLatch;
        volatile String extra = "";
        volatile int mtu = 23;
        volatile int lastConnStatus = -1;

        GattSession(Context ctx, ProbeLog log, String mac, String serviceUuid,
                    String charUuid, boolean readChar) {
            this(ctx, log, mac, serviceUuid, charUuid, readChar, false);
        }

        GattSession(Context ctx, ProbeLog log, String mac, String serviceUuid,
                    String charUuid, boolean readChar, boolean autoConnect) {
            this.ctx = ctx;
            this.log = log;
            this.mac = mac;
            this.serviceUuid = serviceUuid;
            this.charUuid = charUuid;
            this.readChar = readChar;
            this.autoConnect = autoConnect;
        }

        boolean isConnected() {
            return connected && gatt != null;
        }

        String connect(long timeoutMs) {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null) return "FAIL 无 BluetoothAdapter";
            BluetoothDevice dev;
            try {
                dev = adapter.getRemoteDevice(mac);
            } catch (Throwable t) {
                return "FAIL MAC 非法：" + t;
            }
            connLatch = new CountDownLatch(1);
            try {
                gatt = dev.connectGatt(ctx, autoConnect, callback, BluetoothDevice.TRANSPORT_LE);
            } catch (Throwable t) {
                return "FAIL connectGatt 异常：" + t;
            }
            if (gatt == null) return "FAIL connectGatt 返回 null";
            try {
                if (!connLatch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
                    return "FAIL 连接超时 " + timeoutMs + "ms";
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return "FAIL 连接被中断";
            }
            return connected ? "OK 已连接" : "FAIL 未连接";
        }

        String discover(long timeoutMs) {
            if (!connected || gatt == null) return "";
            discoverLatch = new CountDownLatch(1);
            try {
                if (!gatt.discoverServices()) return " | FAIL discoverServices 返回 false";
                if (!discoverLatch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
                    return " | FAIL 服务发现超时";
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return " | FAIL 服务发现被中断";
            } catch (Throwable t) {
                return " | FAIL discoverServices 异常：" + t;
            }
            StringBuilder sb = new StringBuilder(" | 服务=");
            List<BluetoothGattService> services = gatt.getServices();
            sb.append(services == null ? 0 : services.size());
            if (serviceUuid != null && serviceUuid.trim().length() > 0) {
                UUID su = safeUuid(serviceUuid);
                if (su == null) {
                    sb.append(" | Service UUID 格式非法");
                } else {
                    BluetoothGattService svc = gatt.getService(su);
                    sb.append(" | 目标服务=").append(svc != null ? "命中" : "缺失");
                    if (svc != null) {
                        List<BluetoothGattCharacteristic> chars = svc.getCharacteristics();
                        sb.append(" 特征值=").append(chars == null ? 0 : chars.size());
                        for (BluetoothGattCharacteristic c : chars == null
                                ? new ArrayList<BluetoothGattCharacteristic>() : chars) {
                            sb.append(" [").append(c.getUuid()).append("]");
                        }
                    }
                }
            }
            if (readChar && charUuid != null && charUuid.trim().length() > 0) {
                UUID cu = safeUuid(charUuid);
                if (cu == null) {
                    sb.append(" | Characteristic UUID 格式非法");
                } else {
                    BluetoothGattCharacteristic target = findCharacteristic(cu);
                    if (target == null) {
                        sb.append(" | 目标特征值缺失");
                    } else {
                        readLatch = new CountDownLatch(1);
                        try {
                            if (gatt.readCharacteristic(target)) {
                                if (readLatch.await(4000, TimeUnit.MILLISECONDS)) {
                                    sb.append(" | 读值=").append(extra);
                                } else {
                                    sb.append(" | 读特征值超时");
                                }
                            } else {
                                sb.append(" | readCharacteristic 返回 false");
                            }
                        } catch (Throwable t) {
                            sb.append(" | 读特征值异常：").append(t);
                        }
                    }
                }
            }
            return sb.toString();
        }

        /** 单次只读特征值（用于并发数据流与重连探测，不写 CCCD）。 */
        String readOnce(UUID cu, long timeoutMs) {
            if (!connected || gatt == null) return "FAIL 未连接";
            BluetoothGattCharacteristic target = findCharacteristic(cu);
            if (target == null) return "FAIL 特征值缺失";
            readLatch = new CountDownLatch(1);
            extra = "";
            try {
                if (!gatt.readCharacteristic(target)) return "FAIL readCharacteristic 返回 false";
                if (!readLatch.await(timeoutMs, TimeUnit.MILLISECONDS)) return "FAIL 读超时";
                return extra.startsWith("读失败") ? ("FAIL " + extra) : ("OK " + extra);
            } catch (Throwable t) {
                return "FAIL 异常 " + t;
            }
        }

        private BluetoothGattCharacteristic findCharacteristic(UUID cu) {
            List<BluetoothGattService> services = gatt.getServices();
            if (services == null) return null;
            for (BluetoothGattService svc : services) {
                List<BluetoothGattCharacteristic> chars = svc.getCharacteristics();
                if (chars == null) continue;
                for (BluetoothGattCharacteristic c : chars) {
                    if (cu.equals(c.getUuid())) return c;
                }
            }
            return null;
        }

        void close() {
            connected = false;
            BluetoothGatt g = gatt;
            gatt = null;
            if (g != null) {
                try {
                    g.close();
                } catch (Throwable ignored) {
                }
            }
            if (connLatch != null) connLatch.countDown();
            if (discoverLatch != null) discoverLatch.countDown();
            if (readLatch != null) readLatch.countDown();
        }

        private final BluetoothGattCallback callback = new BluetoothGattCallback() {
            @Override
            public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
                lastConnStatus = status;
                if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                    connected = true;
                    log.i("BLE/GATT", mac + " 连接成功");
                } else {
                    connected = false;
                    log.w("BLE/GATT", mac + " 断开 status=" + status + " newState=" + newState);
                }
                if (connLatch != null) connLatch.countDown();
            }

            @Override
            public void onServicesDiscovered(BluetoothGatt g, int status) {
                log.i("BLE/GATT", mac + " 服务发现 status=" + status);
                if (discoverLatch != null) discoverLatch.countDown();
            }

            @Override
            public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c,
                                             int status) {
                byte[] value = c == null ? null : c.getValue();
                extra = status == BluetoothGatt.GATT_SUCCESS ? hex(value) : ("读失败 status=" + status);
                if (readLatch != null) readLatch.countDown();
            }

            @Override
            public void onMtuChanged(BluetoothGatt g, int mtuValue, int status) {
                mtu = mtuValue;
                log.i("BLE/GATT", mac + " MTU=" + mtuValue + " status=" + status);
            }
        };
    }

    private static String hex(byte[] data) {
        if (data == null) return "(null)";
        StringBuilder sb = new StringBuilder();
        for (byte b : data) sb.append(String.format(Locale.ROOT, "%02X", b & 0xFF));
        return sb.toString();
    }

    private static UUID safeUuid(String s) {
        try {
            return UUID.fromString(s.trim());
        } catch (Throwable t) {
            return null;
        }
    }
}
