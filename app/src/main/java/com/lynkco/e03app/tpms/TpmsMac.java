package com.lynkco.e03app.tpms;

import java.util.Locale;

/** MAC 地址校验与归一化：AA:BB:CC:DD:EE:FF；接受小写并统一为大写。 */
public final class TpmsMac {
    private static final int[] PREFIX_COLONS = {2, 5, 8, 11, 14};

    private TpmsMac() {
    }

    /** 合法返回大写规范形式，不合法返回 null。 */
    public static String normalize(String raw) {
        if (raw == null || raw.length() != 17) {
            return null;
        }
        String upper = raw.toUpperCase(Locale.US);
        for (int i = 0; i < upper.length(); i++) {
            char c = upper.charAt(i);
            boolean colonPosition = false;
            for (int p : PREFIX_COLONS) {
                if (p == i) {
                    colonPosition = true;
                    break;
                }
            }
            if (colonPosition) {
                if (c != ':') {
                    return null;
                }
            } else if (!isHex(c)) {
                return null;
            }
        }
        return upper;
    }

    public static boolean isValid(String raw) {
        return normalize(raw) != null;
    }

    private static boolean isHex(char c) {
        return (c >= '0' && c <= '9') || (c >= 'A' && c <= 'F');
    }
}
