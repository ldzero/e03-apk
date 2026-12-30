package com.lynkco.e03app;

import com.lynkco.e03app.car.CarRepositoryTests;
import com.lynkco.e03app.car.DriveLockPolicyTests;
import com.lynkco.e03app.car.DriveModeGuardTests;
import com.lynkco.e03app.car.FuelReaderTests;
import com.lynkco.e03app.car.IssGuardTests;
import com.lynkco.e03app.data.FreshnessTests;
import com.lynkco.e03app.data.SettingsTests;
import com.lynkco.e03app.data.UnitConverterTests;
import com.lynkco.e03app.data.WidgetPublishPolicyTests;
import com.lynkco.e03app.data.WidgetSizeResolverTests;
import com.lynkco.e03app.data.WidgetStateStoreTests;
import com.lynkco.e03app.data.WidgetStatusResolverTests;
import com.lynkco.e03app.tpms.TpmsConfigImporterTests;
import com.lynkco.e03app.tpms.TpmsImportPreviewTests;
import com.lynkco.e03app.util.JsonTests;
import com.lynkco.e03app.util.LogTests;
import com.lynkco.e03app.widget.WidgetLayoutConsistencyTests;

/** 桌面 JVM L2 测试入口。 */
public final class TestMain {
    private TestMain() {
    }

    public static void main(String[] args) throws Exception {
        LogTests.run();
        CarRepositoryTests.run();
        FuelReaderTests.run();
        FreshnessTests.run();
        DriveModeGuardTests.run();
        DriveLockPolicyTests.run();
        IssGuardTests.run();
        JsonTests.run();
        SettingsTests.run();
        TpmsConfigImporterTests.run();
        TpmsImportPreviewTests.run();
        UnitConverterTests.run();
        WidgetStateStoreTests.run();
        WidgetStatusResolverTests.run();
        WidgetSizeResolverTests.run();
        WidgetPublishPolicyTests.run();
        WidgetLayoutConsistencyTests.run();
        System.out.println("ALL L2 TESTS PASSED");
    }
}
