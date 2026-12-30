package com.lynkco.e03app.core;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

import com.lynkco.e03app.util.AppLog;

/** 常驻核心服务空壳：手动启动后立即进入前台，通知常驻。 */
public class CoreService extends Service {
    public static final String ACTION_START = "com.lynkco.e03app.action.START";
    public static final String ACTION_STOP = "com.lynkco.e03app.action.STOP";

    private static volatile boolean running;
    private boolean foregroundStarted;

    /** 当前进程内 CoreService 是否存活（供小工具 Provider 判断缓存 serviceAlive 是否可信）。 */
    public static boolean isRunning() {
        return running;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        AppLog.init(getFilesDir(), getExternalFilesDir(null));
        NotificationHelper.ensureChannel(this);
        AppLog.i(AppLog.TAG_CORE, "CoreService onCreate");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            AppLog.i(AppLog.TAG_CORE, "CoreService stop requested");
            stopForeground(true);
            foregroundStarted = false;
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!foregroundStarted) {
            startForeground(NotificationHelper.NOTIFICATION_ID, NotificationHelper.build(this));
            foregroundStarted = true;
            AppLog.i(AppLog.TAG_CORE, "CoreService started in foreground");
        } else {
            AppLog.d(AppLog.TAG_CORE, "CoreService start ignored (already foreground)");
        }
        CarSession.get(this).start();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        AppLog.i(AppLog.TAG_CORE, "CoreService onDestroy");
        running = false;
        CarSession.get(this).stop();
        AppLog.flush();
        stopForeground(true);
        foregroundStarted = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
