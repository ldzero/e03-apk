package com.lynkco.e03app.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 最小 JSON 编解码（纯 Java，不依赖 org.json）。
 * 解析结果：对象为 LinkedHashMap，数组为 ArrayList，字符串为 String，
 * 整数为 Long，小数为 Double，布尔为 Boolean，null 为 null。
 */
public final class Json {
    public static final int MAX_DEPTH = 64;

    public static final class ParseException extends Exception {
        private static final long serialVersionUID = 1L;

        public ParseException(String message) {
            super(message);
        }
    }

    private Json() {
    }

    public static Object parse(String text) throws ParseException {
        if (text == null) {
            throw new ParseException("输入为空");
        }
        Parser parser = new Parser(text);
        parser.skipWhitespace();
        if (parser.atEnd()) {
            throw new ParseException("输入为空");
        }
        Object value = parser.parseValue(0);
        parser.skipWhitespace();
        if (!parser.atEnd()) {
            throw new ParseException("JSON 尾部有多余内容，位置 " + parser.position());
        }
        return value;
    }

    public static String stringify(Object value) {
        StringBuilder out = new StringBuilder();
        writeValue(out, value);
        return out.toString();
    }

    private static void writeValue(StringBuilder out, Object value) {
        if (value == null) {
            out.append("null");
        } else if (value instanceof Boolean) {
            out.append(((Boolean) value).booleanValue() ? "true" : "false");
        } else if (value instanceof String) {
            writeString(out, (String) value);
        } else if (value instanceof Integer || value instanceof Long
                || value instanceof Short || value instanceof Byte) {
            out.append(value.toString());
        } else if (value instanceof Float || value instanceof Double) {
            double d = ((Number) value).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) {
                throw new IllegalArgumentException("JSON 不支持 NaN/Infinity");
            }
            out.append(value.toString());
        } else if (value instanceof Map) {
            writeObject(out, (Map<?, ?>) value);
        } else if (value instanceof List) {
            writeArray(out, (List<?>) value);
        } else {
            throw new IllegalArgumentException("不支持的 JSON 类型: "
                    + value.getClass().getName());
        }
    }

    private static void writeObject(StringBuilder out, Map<?, ?> map) {
        out.append('{');
        boolean first = true;
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String)) {
                throw new IllegalArgumentException("JSON 对象的键必须为字符串");
            }
            if (!first) {
                out.append(',');
            }
            first = false;
            writeString(out, (String) entry.getKey());
            out.append(':');
            writeValue(out, entry.getValue());
        }
        out.append('}');
    }

    private static void writeArray(StringBuilder out, List<?> list) {
        out.append('[');
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            writeValue(out, list.get(i));
        }
        out.append(']');
    }

    private static void writeString(StringBuilder out, String value) {
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"':
                    out.append("\\\"");
                    break;
                case '\\':
                    out.append("\\\\");
                    break;
                case '\b':
                    out.append("\\b");
                    break;
                case '\f':
                    out.append("\\f");
                    break;
                case '\n':
                    out.append("\\n");
                    break;
                case '\r':
                    out.append("\\r");
                    break;
                case '\t':
                    out.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        out.append("\\u");
                        String hex = Integer.toHexString(c);
                        for (int k = hex.length(); k < 4; k++) {
                            out.append('0');
                        }
                        out.append(hex);
                    } else {
                        out.append(c);
                    }
                    break;
            }
        }
        out.append('"');
    }

    private static final class Parser {
        private final String text;
        private int pos;

        Parser(String text) {
            this.text = text;
        }

        int position() {
            return pos;
        }

        boolean atEnd() {
            return pos >= text.length();
        }

        void skipWhitespace() {
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                    pos++;
                } else {
                    break;
                }
            }
        }

        Object parseValue(int depth) throws ParseException {
            if (depth > MAX_DEPTH) {
                throw new ParseException("JSON 嵌套超过 " + MAX_DEPTH + " 层");
            }
            skipWhitespace();
            if (atEnd()) {
                throw new ParseException("JSON 意外结束，位置 " + pos);
            }
            char c = text.charAt(pos);
            switch (c) {
                case '{':
                    return parseObject(depth);
                case '[':
                    return parseArray(depth);
                case '"':
                    return parseString();
                case 't':
                    return parseLiteral("true", Boolean.TRUE);
                case 'f':
                    return parseLiteral("false", Boolean.FALSE);
                case 'n':
                    return parseLiteral("null", null);
                default:
                    if (c == '-' || (c >= '0' && c <= '9')) {
                        return parseNumber();
                    }
                    throw new ParseException("JSON 非法字符 '" + c + "'，位置 " + pos);
            }
        }

        private Object parseLiteral(String literal, Object value) throws ParseException {
            if (!text.startsWith(literal, pos)) {
                throw new ParseException("JSON 非法字面量，位置 " + pos);
            }
            pos += literal.length();
            return value;
        }

        private Map<String, Object> parseObject(int depth) throws ParseException {
            pos++;
            Map<String, Object> map = new LinkedHashMap<String, Object>();
            skipWhitespace();
            if (!atEnd() && text.charAt(pos) == '}') {
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                if (atEnd() || text.charAt(pos) != '"') {
                    throw new ParseException("JSON 对象的键必须为字符串，位置 " + pos);
                }
                String key = parseString();
                skipWhitespace();
                if (atEnd() || text.charAt(pos) != ':') {
                    throw new ParseException("JSON 缺少 ':'，位置 " + pos);
                }
                pos++;
                Object value = parseValue(depth + 1);
                if (map.containsKey(key)) {
                    throw new ParseException("JSON 存在重复键: " + key);
                }
                map.put(key, value);
                skipWhitespace();
                if (atEnd()) {
                    throw new ParseException("JSON 对象未闭合，位置 " + pos);
                }
                char c = text.charAt(pos);
                if (c == ',') {
                    pos++;
                } else if (c == '}') {
                    pos++;
                    return map;
                } else {
                    throw new ParseException("JSON 对象缺少 ',' 或 '}'，位置 " + pos);
                }
            }
        }

        private List<Object> parseArray(int depth) throws ParseException {
            pos++;
            List<Object> list = new ArrayList<Object>();
            skipWhitespace();
            if (!atEnd() && text.charAt(pos) == ']') {
                pos++;
                return list;
            }
            while (true) {
                Object value = parseValue(depth + 1);
                list.add(value);
                skipWhitespace();
                if (atEnd()) {
                    throw new ParseException("JSON 数组未闭合，位置 " + pos);
                }
                char c = text.charAt(pos);
                if (c == ',') {
                    pos++;
                } else if (c == ']') {
                    pos++;
                    return list;
                } else {
                    throw new ParseException("JSON 数组缺少 ',' 或 ']'，位置 " + pos);
                }
            }
        }

        private String parseString() throws ParseException {
            pos++;
            StringBuilder out = new StringBuilder();
            while (true) {
                if (atEnd()) {
                    throw new ParseException("JSON 字符串未闭合");
                }
                char c = text.charAt(pos);
                if (c == '"') {
                    pos++;
                    return out.toString();
                }
                if (c == '\\') {
                    pos++;
                    if (atEnd()) {
                        throw new ParseException("JSON 转义未完成");
                    }
                    char e = text.charAt(pos);
                    pos++;
                    switch (e) {
                        case '"':
                            out.append('"');
                            break;
                        case '\\':
                            out.append('\\');
                            break;
                        case '/':
                            out.append('/');
                            break;
                        case 'b':
                            out.append('\b');
                            break;
                        case 'f':
                            out.append('\f');
                            break;
                        case 'n':
                            out.append('\n');
                            break;
                        case 'r':
                            out.append('\r');
                            break;
                        case 't':
                            out.append('\t');
                            break;
                        case 'u':
                            out.append(parseUnicodeEscape());
                            break;
                        default:
                            throw new ParseException("JSON 非法转义 \\" + e + "，位置 " + (pos - 1));
                    }
                } else if (c < 0x20) {
                    throw new ParseException("JSON 字符串包含未转义控制字符，位置 " + pos);
                } else {
                    out.append(c);
                    pos++;
                }
            }
        }

        private char parseUnicodeEscape() throws ParseException {
            if (pos + 4 > text.length()) {
                throw new ParseException("JSON \\u 转义不完整");
            }
            int value = 0;
            for (int i = 0; i < 4; i++) {
                char h = text.charAt(pos + i);
                int digit;
                if (h >= '0' && h <= '9') {
                    digit = h - '0';
                } else if (h >= 'a' && h <= 'f') {
                    digit = h - 'a' + 10;
                } else if (h >= 'A' && h <= 'F') {
                    digit = h - 'A' + 10;
                } else {
                    throw new ParseException("JSON \\u 转义含非法字符，位置 " + (pos + i));
                }
                value = (value << 4) | digit;
            }
            pos += 4;
            return (char) value;
        }

        private Number parseNumber() throws ParseException {
            int start = pos;
            if (text.charAt(pos) == '-') {
                pos++;
            }
            if (atEnd()) {
                throw new ParseException("JSON 数字不完整，位置 " + start);
            }
            char first = text.charAt(pos);
            if (first == '0') {
                pos++;
                if (!atEnd() && isDigit(text.charAt(pos))) {
                    throw new ParseException("JSON 数字不允许前导 0，位置 " + pos);
                }
            } else if (first >= '1' && first <= '9') {
                pos++;
                while (!atEnd() && isDigit(text.charAt(pos))) {
                    pos++;
                }
            } else {
                throw new ParseException("JSON 数字格式非法，位置 " + start);
            }
            boolean isFloat = false;
            if (!atEnd() && text.charAt(pos) == '.') {
                isFloat = true;
                pos++;
                if (atEnd() || !isDigit(text.charAt(pos))) {
                    throw new ParseException("JSON 小数点后缺少数字，位置 " + pos);
                }
                while (!atEnd() && isDigit(text.charAt(pos))) {
                    pos++;
                }
            }
            if (!atEnd() && (text.charAt(pos) == 'e' || text.charAt(pos) == 'E')) {
                isFloat = true;
                pos++;
                if (!atEnd() && (text.charAt(pos) == '+' || text.charAt(pos) == '-')) {
                    pos++;
                }
                if (atEnd() || !isDigit(text.charAt(pos))) {
                    throw new ParseException("JSON 指数缺少数字，位置 " + pos);
                }
                while (!atEnd() && isDigit(text.charAt(pos))) {
                    pos++;
                }
            }
            String raw = text.substring(start, pos);
            if (!isFloat) {
                try {
                    return Long.valueOf(raw);
                } catch (NumberFormatException ignored) {
                    // 超出 long 范围时回退 double
                }
            }
            double d;
            try {
                d = Double.parseDouble(raw);
            } catch (NumberFormatException e) {
                throw new ParseException("JSON 数字格式非法，位置 " + start);
            }
            if (Double.isNaN(d) || Double.isInfinite(d)) {
                throw new ParseException("JSON 数字超出范围，位置 " + start);
            }
            return Double.valueOf(d);
        }

        private static boolean isDigit(char c) {
            return c >= '0' && c <= '9';
        }
    }
}
