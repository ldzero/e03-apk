package com.lynkco.e03probe;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.Handler;
import android.view.KeyEvent;
import android.os.Looper;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 语音助手能力探针（只读 / 被动监听）。
 *
 * 不调用 requestKeysInterception（避免干扰原厂物理按键与驾驶模式旋钮分发），
 * 不发送 ACTION_VOICE_LAUNCH，只检查通道可见性并被动监听 OEM 语音/按键广播。
 * E03 实测：无方控语音键，语音唤醒助手时系统同样发出 ACTION_VOICE，但不带按键码 extra。
 * 口径来自 lynkco-oem-enhancer 的 OemKeyProtocol / AdaptapiInputHub / VoiceKeyInterceptor。
 */
final class VoiceProbe {
    private static final String ACTION_VOICE = "ecarx.intent.action.ECARX_KEY_RVOICEASSIST_EVENT";
    private static final String ACTION_VOICE_LAUNCH = "ecarx.intent.action.ECARX_KEY_EVENT_RVOICE_EVENT";
    private static final String ACTION_CUSTOM = "ecarx.intent.action.ECARX_KEY_CUSTOM_EVENT";
    private static final String ACTION_SRC = "ecarx.intent.action.ECARX_KEY_RSRC_EVENT";
    private static final String ACTION_CALL = "ecarx.intent.action.ECARX_KEY_RCALL_EVENT";
    private static final String ACTION_MULTI = "ecarx.intent.action.ECARX_KEY_RMULTIFUNCTION_EVENT";
    private static final String EXTRA_KEY_TYPE = "ecarx.extra.ECARX_KEY_EVENT_TYPE";
    private static final String EXTRA_KEY_ACTION = "ecarx.extra.ECARX_KEY_ACTION_TYPE";
    private static final String EXTRA_KEY_EVENT = "android.intent.extra.KEY_EVENT";
    private static final String PERMISSION_PLUGIN = "com.android.systemui.permission.PLUGIN";
    private static final int[] VOICE_KEY_CODES = new int[]{
            200231, 400001, 219, 231, 84, 112, 108, 204, 85};

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private VoiceProbe() {}

    /** 通道可见性检查：Input 类、语音键码、OEM 广播接收方、唤起权限。 */
    static String checkEnvironment(Context ctx, ProbeLog log) {
        log.i("VOICE", "=== 语音助手通道检查（只读）===");
        StringBuilder sb = new StringBuilder();

        boolean inputVisible = false;
        boolean callbackVisible = false;
        try {
            Class.forName("com.ecarx.xui.adaptapi.input.Input");
            inputVisible = true;
        } catch (Throwable ignored) {
        }
        try {
            Class.forName("com.ecarx.xui.adaptapi.input.IKeyCallback");
            callbackVisible = true;
        } catch (Throwable ignored) {
        }
        sb.append("Input 类可见=").append(inputVisible)
                .append(" | IKeyCallback 可见=").append(callbackVisible)
                .append(" | 语音键候选码=").append(join(VOICE_KEY_CODES)).append('\n');
        sb.append("说明：Input 拦截会抢占原厂按键，本探针不调用 requestKeysInterception\n");
        log.i("VOICE", sb.toString().trim());

        String[] actions = new String[]{
                ACTION_VOICE, ACTION_VOICE_LAUNCH, ACTION_CUSTOM, ACTION_SRC, ACTION_CALL, ACTION_MULTI};
        for (String a : actions) {
            int receivers = countReceivers(ctx, a);
            String line = "  " + a + " 静态接收方=" + receivers;
            sb.append(line).append('\n');
            log.i("VOICE/ACTION", line.trim());
        }
        int granted = ctx.checkSelfPermission(PERMISSION_PLUGIN);
        sb.append("  ").append(PERMISSION_PLUGIN).append("=")
                .append(granted == PackageManager.PERMISSION_GRANTED ? "已授" : "未授")
                .append("（唤起原厂语音助手广播所需）\n");
        sb.append("结论：用下方「监听 OEM 语音广播 30 秒」并语音唤醒助手，观察实际 action 与 extras");
        return sb.toString();
    }

    /** 动态注册 OEM 语音/按键广播接收器 30 秒，统计语音唤醒与按键事件。 */
    static String listenOemVoiceKey(Context ctx, ProbeLog log, int seconds) {
        log.i("VOICE", "=== 监听 OEM 语音/按键广播 " + seconds + "s（此时可语音唤醒助手）===");
        AtomicInteger count = new AtomicInteger();
        StringBuilder detail = new StringBuilder();
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String a = intent.getAction();
                int key = intent.getIntExtra(EXTRA_KEY_TYPE, -1);
                int type = intent.getIntExtra(EXTRA_KEY_ACTION, -1);
                KeyEvent ke = intent.getParcelableExtra(EXTRA_KEY_EVENT);
                if (ke != null && key == -1) key = ke.getKeyCode();
                boolean isVoice = key == -1 || isVoiceCode(key);
                count.incrementAndGet();
                String line = (isVoice ? "[语音键候选] " : "[其他键] ")
                        + a + " keyType=" + key + " actionType=" + type
                        + (type == 0 ? "(单击)" : type == 1 ? "(长按)" : "")
                        + (ke == null ? "" : " keyEvent=" + ke.getAction() + "/" + ke.getKeyCode());
                detail.append(line).append('\n');
                log.i("VOICE/BCAST", line);
                Bundle extras = intent.getExtras();
                if (extras != null && !extras.isEmpty()) {
                    StringBuilder ex = new StringBuilder();
                    for (String k : extras.keySet()) {
                        Object v = extras.get(k);
                        String vs = String.valueOf(v);
                        if (vs.length() > 160) vs = vs.substring(0, 160) + "...";
                        ex.append(k).append("=").append(vs).append("; ");
                    }
                    String exLine = "EXTRAS: " + ex.toString();
                    detail.append("  ").append(exLine).append('\n');
                    log.i("VOICE/EXTRA", exLine);
                } else {
                    log.i("VOICE/EXTRA", "EXTRAS: (空)");
                }
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(ACTION_VOICE);
        filter.addAction(ACTION_VOICE_LAUNCH);
        filter.addAction(ACTION_CUSTOM);
        filter.addAction(ACTION_SRC);
        filter.addAction(ACTION_CALL);
        filter.addAction(ACTION_MULTI);
        filter.addAction("android.intent.action.MEDIA_BUTTON");
        try {
            ctx.registerReceiver(receiver, filter, null, MAIN);
        } catch (Throwable t) {
            String s = "监听注册失败：" + t;
            log.e("VOICE", s);
            return s;
        }
        final CountDownLatch latch = new CountDownLatch(1);
        MAIN.postDelayed(new Runnable() {
            @Override public void run() { latch.countDown(); }
        }, seconds * 1000L);
        try {
            latch.await(seconds + 5L, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            try {
                ctx.unregisterReceiver(receiver);
            } catch (Throwable ignored) {
            }
        }
        String s = "监听结束：共收到 " + count.get() + " 条 OEM 按键广播\n"
                + (detail.length() == 0 ? "（未收到广播：可能未语音唤醒助手，或广播被系统独占/未放行）\n" : detail)
                + "判定：收到 ACTION_VOICE 即具备语音唤醒事件被动感知条件；keyType=200231 表示方控键，E03 语音唤醒时该 extra 为空";
        log.i("VOICE", s);
        return s;
    }

    private static boolean isVoiceCode(int key) {
        for (int c : VOICE_KEY_CODES) if (c == key) return true;
        return false;
    }

    private static int countReceivers(Context ctx, String action) {
        try {
            List<ResolveInfo> list = ctx.getPackageManager().queryBroadcastReceivers(
                    new Intent(action), PackageManager.MATCH_DISABLED_COMPONENTS);
            return list == null ? 0 : list.size();
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private static String join(int[] arr) {
        StringBuilder sb = new StringBuilder();
        for (int v : arr) {
            if (sb.length() > 0) sb.append(',');
            sb.append(v);
        }
        return sb.toString();
    }
}
