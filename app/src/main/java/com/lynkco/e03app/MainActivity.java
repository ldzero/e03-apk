package com.lynkco.e03app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import com.lynkco.e03app.ui.MainViewBinder;
import com.lynkco.e03app.ui.PermissionCardView;
import com.lynkco.e03app.util.AppLog;

public class MainActivity extends Activity {
    private MainViewBinder binder;
    private PermissionCardView permissionCard;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppLog.init(getFilesDir(), getExternalFilesDir(null));
        setContentView(R.layout.activity_main);
        binder = new MainViewBinder(this);
        permissionCard = findViewById(R.id.permission_card_view);
    }

    @Override
    protected void onStart() {
        super.onStart();
        binder.start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (permissionCard != null) {
            permissionCard.refresh();
        }
        binder.refreshNow();
    }

    @Override
    protected void onStop() {
        binder.stop();
        super.onStop();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (permissionCard != null) {
            permissionCard.refresh();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (binder == null || requestCode != MainViewBinder.REQUEST_CODE_TPMS_IMPORT) {
            return;
        }
        Uri uri = resultCode == RESULT_OK && data != null ? data.getData() : null;
        if (uri != null) {
            binder.importTpmsConfig(uri);
        }
    }
}
