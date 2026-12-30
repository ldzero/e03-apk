package com.lynkco.e03app.data;

/** SDD 5.8.3 胎压单位换算 L2 测试（纯 JVM）。 */
public final class UnitConverterTests {
    private UnitConverterTests() {
    }

    public static void run() {
        checkClose(UnitConverter.kpaToBar(240), 2.4f, 0.001f, "240 kPa = 2.4 bar");
        checkClose(UnitConverter.kpaToBar(220), 2.2f, 0.001f, "220 kPa = 2.2 bar");
        check(Float.isNaN(UnitConverter.kpaToBar(0)), "0 kPa 无数据");
        check(Float.isNaN(UnitConverter.kpaToBar(-128)), "-128 哨兵无数据");
        check(Float.isNaN(UnitConverter.kpaToBar(TyreState.PRESSURE_UNKNOWN)), "-1 哨兵无数据");

        checkClose(UnitConverter.kpaToPsi(240), 34.8091f, 0.01f, "240 kPa ≈ 34.8 psi");
        checkClose(UnitConverter.kpaToPsi(220), 31.9084f, 0.01f, "220 kPa ≈ 31.9 psi");
        check(Float.isNaN(UnitConverter.kpaToPsi(0)), "0 kPa 无 psi");

        checkClose(UnitConverter.barToKpa(2.4f), 240.0f, 0.01f, "2.4 bar = 240 kPa");
        checkClose(UnitConverter.barToKpa(2.0f), 200.0f, 0.01f, "2.0 bar = 200 kPa");
        check(Float.isNaN(UnitConverter.barToKpa(0f)), "0 bar 非法");
        check(Float.isNaN(UnitConverter.barToKpa(-1f)), "负 bar 非法");
        check(Float.isNaN(UnitConverter.barToKpa(Float.NaN)), "NaN bar 非法");
        check(Float.isNaN(UnitConverter.barToKpa(Float.POSITIVE_INFINITY)), "Infinity bar 非法");

        check("2.4".equals(UnitConverter.formatPressure(240, "bar")), "bar 1 位小数");
        check("2.4".equals(UnitConverter.formatPressure(240, "BAR")), "单位大小写不敏感");
        check("34.8".equals(UnitConverter.formatPressure(240, "psi")), "psi 1 位小数");
        check("240".equals(UnitConverter.formatPressure(240, "kpa")), "kpa 整数");
        check("2.4".equals(UnitConverter.formatPressure(240, null)), "空单位回退 bar");
        check("2.4".equals(UnitConverter.formatPressure(240, "mbar")), "非法单位回退 bar");
        check("--".equals(UnitConverter.formatPressure(0, "bar")), "0 显示 --");
        check("--".equals(UnitConverter.formatPressure(TyreState.PRESSURE_UNKNOWN, "psi")), "-1 显示 --");
        check("--".equals(UnitConverter.formatPressure(-128, "kpa")), "-128 显示 --");
        System.out.println("UnitConverterTests: 22 assertions passed");
    }

    private static void checkClose(float actual, float expected, float delta, String message) {
        if (Float.isNaN(actual) || Math.abs(actual - expected) > delta) {
            throw new AssertionError(message + " expected=" + expected + " actual=" + actual);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
