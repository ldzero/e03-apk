package com.lynkco.e03probe;

import android.service.notification.NotificationListenerService;

/**
 * v9：通知监听自启通道。
 * 用户/ADB 授权通知使用权后，系统启动时会主动绑定已授权的 listener，
 * 不依赖被 AppPolicy 拦截的 BOOT_COMPLETED 广播。
 */
public class BootNotificationListener extends NotificationListenerService {
    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        BootTrigger.onTrigger(this, "notification_listener");
    }

    @Override
    public void onListenerDisconnected() {
        super.onListenerDisconnected();
        BootLog.append(this, "TRIGGER", "notification_listener disconnected");
    }
}
