package com.lynkco.e03app.core;

import android.content.Context;
import android.content.Intent;

/** 仅手动启停当前进程内服务；不注册任何自启 Receiver。 */
public final class ServiceController {
    private ServiceController() {
    }

    public static void start(Context context) {
        Intent intent = new Intent(context, CoreService.class);
        intent.setAction(CoreService.ACTION_START);
        context.startForegroundService(intent);
    }

    public static void stop(Context context) {
        context.stopService(new Intent(context, CoreService.class));
    }
}
