package com.lynkco.e03app.core;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

public class CoreService extends Service {

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
