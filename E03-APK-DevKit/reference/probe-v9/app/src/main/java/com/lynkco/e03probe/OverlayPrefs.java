package com.lynkco.e03probe;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * v6 三框浮窗探针的持久化参数。
 *
 * 保存：三框坐标（media/nav/info 的 x,y,w,h）、避让 top/bottom inset、显示模式、
 * 仅桌面显示、强制显示、隐藏白名单、开机自启开关、最近一次开机广播时间。
 */
final class OverlayPrefs {
    static final String NAME = "e03_overlay";
    static final int MODE_OUTLINE = 0;
    static final int MODE_OPAQUE = 1;
    static final int MODE_CALIBRATE = 2;

    static final String[] BOX_NAMES = new String[]{"media", "nav", "info"};

    private OverlayPrefs() {}

    static SharedPreferences sp(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    static int getInt(Context ctx, String key, int def) {
        try {
            return sp(ctx).getInt(key, def);
        } catch (Throwable t) {
            return def;
        }
    }

    static void setInt(Context ctx, String key, int v) {
        sp(ctx).edit().putInt(key, v).apply();
    }

    static boolean getBool(Context ctx, String key, boolean def) {
        try {
            return sp(ctx).getBoolean(key, def);
        } catch (Throwable t) {
            return def;
        }
    }

    static void setBool(Context ctx, String key, boolean v) {
        sp(ctx).edit().putBoolean(key, v).apply();
    }

    static String getString(Context ctx, String key, String def) {
        try {
            String s = sp(ctx).getString(key, def);
            return s == null ? def : s;
        } catch (Throwable t) {
            return def;
        }
    }

    static void setString(Context ctx, String key, String v) {
        sp(ctx).edit().putString(key, v).apply();
    }

    // ---------- 三框坐标 ----------

    static int[] getBox(Context ctx, int index) {
        String n = BOX_NAMES[index];
        return new int[]{
                getInt(ctx, n + "_x", -1), getInt(ctx, n + "_y", -1),
                getInt(ctx, n + "_w", -1), getInt(ctx, n + "_h", -1)
        };
    }

    static void setBox(Context ctx, int index, int x, int y, int w, int h) {
        String n = BOX_NAMES[index];
        sp(ctx).edit()
                .putInt(n + "_x", x).putInt(n + "_y", y)
                .putInt(n + "_w", w).putInt(n + "_h", h)
                .apply();
    }

    static int getTopInset(Context ctx) {
        return getInt(ctx, "top_inset", -1);
    }

    static int getBottomInset(Context ctx) {
        return getInt(ctx, "bottom_inset", -1);
    }

    static void setInsets(Context ctx, int top, int bottom) {
        sp(ctx).edit().putInt("top_inset", top).putInt("bottom_inset", bottom).apply();
    }

    // ---------- 模式/策略/开关 ----------

    static int getMode(Context ctx) {
        return getInt(ctx, "mode", MODE_OUTLINE);
    }

    static void setMode(Context ctx, int mode) {
        setInt(ctx, "mode", mode);
    }

    static boolean isOnlyLauncher(Context ctx) {
        return getBool(ctx, "only_launcher", true);
    }

    static void setOnlyLauncher(Context ctx, boolean v) {
        setBool(ctx, "only_launcher", v);
    }

    static boolean isForceShow(Context ctx) {
        return getBool(ctx, "force_show", false);
    }

    static void setForceShow(Context ctx, boolean v) {
        setBool(ctx, "force_show", v);
    }

    static boolean isEnabled(Context ctx) {
        return getBool(ctx, "enabled", false);
    }

    static void setEnabled(Context ctx, boolean v) {
        setBool(ctx, "enabled", v);
    }

    static String getWhitelist(Context ctx) {
        return getString(ctx, "whitelist", "");
    }

    static void setWhitelist(Context ctx, String v) {
        setString(ctx, "whitelist", v == null ? "" : v.trim());
    }

    // ---------- 最近一次开机广播 ----------

    static String getLastBoot(Context ctx) {
        return getString(ctx, "last_boot", "(尚未收到开机广播)");
    }

    static void setLastBoot(Context ctx, String action, int bootCount) {
        String ts;
        try {
            ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
        } catch (Throwable t) {
            ts = String.valueOf(System.currentTimeMillis());
        }
        setString(ctx, "last_boot", ts + " action=" + action + " bootCount=" + bootCount);
    }

    // ---------- v9：最近一次自启动触发 ----------

    static String getLastTrigger(Context ctx) {
        return getString(ctx, "last_trigger", "(尚未收到触发)");
    }

    static void setLastTrigger(Context ctx, String source, int bootCount, long bootMs) {
        String ts;
        try {
            ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
        } catch (Throwable t) {
            ts = String.valueOf(System.currentTimeMillis());
        }
        setString(ctx, "last_trigger", ts + " source=" + source
                + " bootCount=" + bootCount + " bootMs=" + bootMs);
    }

    // ---------- 编辑文本格式：media=x,y,w,h; nav=x,y,w,h; info=x,y,w,h ----------

    static String formatCoordsForEdit(int[][] boxes) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            if (i > 0) sb.append("; ");
            sb.append(BOX_NAMES[i]).append('=').append(boxes[i][0]).append(',')
                    .append(boxes[i][1]).append(',').append(boxes[i][2]).append(',').append(boxes[i][3]);
        }
        return sb.toString();
    }

    /**
     * 解析 "media=x,y,w,h; nav=x,y,w,h; info=x,y,w,h"，未提供的框保持原值。
     * @return null=成功，否则错误说明
     */
    static String parseAndSaveCoords(Context ctx, String text) {
        if (text == null || text.trim().length() == 0) return "坐标文本为空";
        String[] parts = text.split(";");
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i].trim();
            if (p.length() == 0) continue;
            int eq = p.indexOf('=');
            if (eq <= 0) return "格式错误（缺少 =）：" + p;
            String name = p.substring(0, eq).trim().toLowerCase(Locale.ROOT);
            int idx = -1;
            for (int j = 0; j < BOX_NAMES.length; j++) {
                if (BOX_NAMES[j].equals(name)) { idx = j; break; }
            }
            if (idx < 0) return "未知框名：" + name;
            String[] nums = p.substring(eq + 1).trim().split(",");
            if (nums.length != 4) return name + " 需要 4 个数字 x,y,w,h";
            int[] v = new int[4];
            for (int j = 0; j < 4; j++) {
                try {
                    v[j] = Integer.parseInt(nums[j].trim());
                } catch (Throwable t) {
                    return name + " 数字解析失败：" + nums[j];
                }
            }
            if (v[2] <= 0 || v[3] <= 0) return name + " 宽高必须 > 0";
            setBox(ctx, idx, v[0], v[1], v[2], v[3]);
        }
        return null;
    }

    static String formatInsetsForEdit(Context ctx) {
        return getTopInset(ctx) + "," + getBottomInset(ctx);
    }

    /** 解析 "top,bottom"；-1 表示使用默认值；返回 null=成功，否则错误说明。 */
    static String parseAndSaveInsets(Context ctx, String text) {
        if (text == null || text.trim().length() == 0) {
            setInsets(ctx, -1, -1);
            return null;
        }
        String[] nums = text.trim().split(",");
        if (nums.length != 2) return "避让需要 2 个数字：topInset,bottomInset（-1 表示默认）";
        try {
            int top = Integer.parseInt(nums[0].trim());
            int bottom = Integer.parseInt(nums[1].trim());
            if (top < -1 || bottom < -1) return "避让不能小于 -1";
            setInsets(ctx, top, bottom);
            return null;
        } catch (Throwable t) {
            return "避让数字解析失败：" + text;
        }
    }
}
