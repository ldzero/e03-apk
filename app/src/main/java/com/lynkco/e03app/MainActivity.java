package com.lynkco.e03app;

import android.app.Activity;
import android.os.Bundle;

import com.lynkco.e03app.ui.MainViewBinder;
import com.lynkco.e03app.util.AppLog;

public class MainActivity extends Activity {
    private MainViewBinder binder;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppLog.init(getFilesDir(), getExternalFilesDir(null));
        setContentView(R.layout.activity_main);
        binder = new MainViewBinder(this);
    }

    @Override
    protected void onStart() {
        super.onStart();
        binder.start();
    }

    @Override
    protected void onStop() {
        binder.stop();
        super.onStop();
    }
}
