package com.lynkco.e03app;

import com.lynkco.e03app.car.CarRepositoryTests;
import com.lynkco.e03app.car.FuelReaderTests;
import com.lynkco.e03app.data.FreshnessTests;
import com.lynkco.e03app.util.LogTests;

/** 桌面 JVM L2 测试入口。 */
public final class TestMain {
    private TestMain() {
    }

    public static void main(String[] args) throws Exception {
        LogTests.run();
        CarRepositoryTests.run();
        FuelReaderTests.run();
        FreshnessTests.run();
        System.out.println("ALL L2 TESTS PASSED");
    }
}
