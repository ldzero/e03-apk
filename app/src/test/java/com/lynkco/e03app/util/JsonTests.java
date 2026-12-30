package com.lynkco.e03app.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 纯 Java 最小 JSON 编解码 L2 测试。 */
public final class JsonTests {
    private JsonTests() {
    }

    public static void run() throws Exception {
        testParseBasics();
        testParseEscapesAndUnicode();
        testParseNumbers();
        testStringifyRoundTrip();
        testRejectInvalid();
        testStringifyRejectsInvalid();
        System.out.println("JsonTests: 6 cases passed");
    }

    private static void testParseBasics() throws Exception {
        Object parsed = Json.parse(
                " {\"a\":1,\"b\":[true,false,null],\"obj\":{\"k\":\"v\"},\"arr\":[]} ");
        check(parsed instanceof Map, "根节点应为对象");
        Map<?, ?> map = (Map<?, ?>) parsed;
        check(((Number) map.get("a")).longValue() == 1L, "整数应解析为 1");
        List<?> list = (List<?>) map.get("b");
        check(list.size() == 3, "数组长度 3");
        check(Boolean.TRUE.equals(list.get(0)), "true");
        check(Boolean.FALSE.equals(list.get(1)), "false");
        check(list.get(2) == null, "null");
        Map<?, ?> nested = (Map<?, ?>) map.get("obj");
        check("v".equals(nested.get("k")), "嵌套对象");
        check(((List<?>) map.get("arr")).isEmpty(), "空数组");

        Object arrayRoot = Json.parse("[1,2,3]");
        check(arrayRoot instanceof List && ((List<?>) arrayRoot).size() == 3, "数组根节点");
    }

    private static void testParseEscapesAndUnicode() throws Exception {
        Object parsed = Json.parse("\"a\\n\\t\\\\\\\"\\/\\b\\f\\r\"");
        check("a\n\t\\\"/\b\f\r".equals(parsed), "转义字符解析");
        Object chinese = Json.parse("\"\\u4e2d\\u6587\"");
        check("中文".equals(chinese), "\\u 中文解析");
        Object emoji = Json.parse("\"\\ud83d\\ude00\"");
        check("\uD83D\uDE00".equals(emoji), "代理对解析");
    }

    private static void testParseNumbers() throws Exception {
        Map<?, ?> map = (Map<?, ?>) Json.parse(
                "{\"int\":1,\"neg\":-2,\"zero\":0,\"big\":9007199254740993,"
                        + "\"dec\":1.5,\"exp\":1e3,\"negExp\":2.5E-2}");
        check(map.get("int") instanceof Long, "整数应为 Long");
        check(((Number) map.get("int")).longValue() == 1L, "1");
        check(((Number) map.get("neg")).longValue() == -2L, "-2");
        check(((Number) map.get("zero")).longValue() == 0L, "0");
        check(((Number) map.get("big")).longValue() == 9007199254740993L, "超大整数精确");
        check(map.get("dec") instanceof Double, "小数应为 Double");
        check(Math.abs(((Number) map.get("dec")).doubleValue() - 1.5) < 1e-9, "1.5");
        check(Math.abs(((Number) map.get("exp")).doubleValue() - 1000.0) < 1e-9, "1e3");
        check(Math.abs(((Number) map.get("negExp")).doubleValue() - 0.025) < 1e-9, "2.5E-2");
    }

    private static void testStringifyRoundTrip() throws Exception {
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("name", "左前\"\\\n");
        root.put("count", Long.valueOf(12L));
        root.put("ratio", Double.valueOf(1.25));
        root.put("ok", Boolean.TRUE);
        root.put("none", null);
        List<Object> list = new ArrayList<Object>();
        list.add("x");
        list.add(Long.valueOf(2L));
        root.put("list", list);

        String json = Json.stringify(root);
        check(json.contains("\"name\":\"左前\\\"\\\\\\n\""), "字符串转义输出");
        Object parsed = Json.parse(json);
        check(parsed instanceof Map, "回读对象");
        Map<?, ?> back = (Map<?, ?>) parsed;
        check("左前\"\\\n".equals(back.get("name")), "字符串回读");
        check(((Number) back.get("count")).longValue() == 12L, "整数回读");
        check(Math.abs(((Number) back.get("ratio")).doubleValue() - 1.25) < 1e-9, "小数回读");
        check(Boolean.TRUE.equals(back.get("ok")), "布尔回读");
        check(back.get("none") == null, "null 回读");
        check(back.get("list") instanceof List, "数组回读");
    }

    private static void testRejectInvalid() {
        String[] badInputs = new String[] {
            "", "   ", "{", "[", "{\"a\":}", "[1,]", "{\"a\":1,}", "{'a':1}", "{a:1}",
            "[1 2]", "1 2", "01", "-", "1.", ".5", "1e", "\"abc",
            "\"bad\\x\"", "\"a" + (char) 1 + "b\"", "{\"a\":1,\"a\":2}", "NaN",
            "Infinity", "{\"a\":1} extra", "truefalse", "[1,", "{\"a\" 1}"
        };
        for (String input : badInputs) {
            boolean rejected = false;
            try {
                Json.parse(input);
            } catch (Json.ParseException e) {
                rejected = true;
            }
            check(rejected, "应拒绝非法 JSON: " + input);
        }

        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < Json.MAX_DEPTH + 5; i++) {
            deep.append('[');
        }
        deep.append('1');
        for (int i = 0; i < Json.MAX_DEPTH + 5; i++) {
            deep.append(']');
        }
        boolean deepRejected = false;
        try {
            Json.parse(deep.toString());
        } catch (Json.ParseException e) {
            deepRejected = true;
        }
        check(deepRejected, "应拒绝过深嵌套");
    }

    private static void testStringifyRejectsInvalid() {
        boolean nanRejected = false;
        try {
            Json.stringify(Float.NaN);
        } catch (IllegalArgumentException e) {
            nanRejected = true;
        }
        check(nanRejected, "不应允许序列化 NaN");

        boolean typeRejected = false;
        try {
            Json.stringify(new Object());
        } catch (IllegalArgumentException e) {
            typeRejected = true;
        }
        check(typeRejected, "不支持的类型应拒绝");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
