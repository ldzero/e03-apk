package com.lynkco.e03probe;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * v6 三框浮窗控制器（H1）：
 *   - 固定 TYPE_APPLICATION_OVERLAY(2038)，不使用 2024/系统内部窗口类型；
 *   - 三个卡片各自是一个独立 2038 窗口，窗口尺寸=卡片尺寸：卡片区域消费点击、窗口外触摸穿透到原厂桌面；
 *   - 支持 描边(OUTLINE) / 不透明底板(OPAQUE) / 标定模式(CALIBRATE，三色半透明 + 坐标角标)；
 *   - 默认避让顶部状态栏(48dp)与底部原厂 Dock(91dp)，坐标与避让值可在界面编辑并持久化。
 *
 * 只做视觉覆盖，不修改原厂 launcher.db / 不注入 / 不申请系统签名权限。
 */
final class OverlayController {
    private static final String[] NAMES = new String[]{"media", "nav", "info"};
    private static final String[] LABELS = new String[]{"MEDIA", "NAV", "INFO"};
    private static final int[] BORDER = new int[]{0xFFFF5252, 0xFF4CAF50, 0xFF42A5F5};
    private static final int[] CAL_FILL = new int[]{0x66FF5252, 0x664CAF50, 0x6642A5F5};
    private static final int OPAQUE_FILL = 0xE8141414;

    private final Context ctx;
    private final WindowManager wm;
    private final View[] views = new View[3];
    private boolean attached = false;
    private final int[][] coords = new int[3][4];
    private int screenW;
    private int screenH;
    private int topInset;
    private int bottomInset;
    private int mode;

    OverlayController(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.wm = (WindowManager) this.ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    boolean isAttached() {
        return attached;
    }

    String modeName() {
        return modeName(mode);
    }

    static String modeName(int m) {
        if (m == OverlayPrefs.MODE_OPAQUE) return "opaque";
        if (m == OverlayPrefs.MODE_CALIBRATE) return "calibrate";
        return "outline";
    }

    /** 静态坐标摘要（不附加窗口，不改变 prefs 中已保存的合法坐标）。 */
    static String coordsSummary(Context ctx) {
        OverlayController c = new OverlayController(ctx);
        c.ensureDefaults();
        return c.summary();
    }

    /** 供界面编辑框展示当前有效坐标。 */
    static int[][] effectiveCoords(Context ctx) {
        OverlayController c = new OverlayController(ctx);
        c.ensureDefaults();
        return c.coords;
    }

    private String summary() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            if (i > 0) sb.append("; ");
            sb.append(NAMES[i]).append('=').append(coords[i][0]).append(',').append(coords[i][1])
                    .append(',').append(coords[i][2]).append(',').append(coords[i][3]);
        }
        sb.append(" | topInset=").append(topInset).append(" bottomInset=").append(bottomInset)
                .append(" screen=").append(screenW).append('x').append(screenH);
        return sb.toString();
    }

    private void ensureDefaults() {
        DisplayMetrics dm = new DisplayMetrics();
        try {
            wm.getDefaultDisplay().getRealMetrics(dm);
        } catch (Throwable t) {
            dm = ctx.getResources().getDisplayMetrics();
        }
        screenW = dm.widthPixels;
        screenH = dm.heightPixels;
        float density = dm.density <= 0f ? 1f : dm.density;
        int top = OverlayPrefs.getTopInset(ctx);
        int bottom = OverlayPrefs.getBottomInset(ctx);
        if (top < 0) top = dp(48, density);
        if (bottom < 0) bottom = dp(91, density);
        if (top + bottom > screenH * 3 / 4) {
            top = 0;
            bottom = 0;
        }
        topInset = top;
        bottomInset = bottom;

        int margin = dp(8, density);
        int gap = dp(8, density);
        int contentW = screenW - margin * 2 - gap * 2;
        if (contentW < 60) contentW = screenW;
        int w0 = contentW * 30 / 100;
        int w1 = contentW * 40 / 100;
        int w2 = contentW - w0 - w1;
        int y = top;
        int h = screenH - top - bottom;
        if (h < 40) h = 40;
        int x0 = margin;
        int x1 = x0 + w0 + gap;
        int x2 = x1 + w1 + gap;
        int[][] def = new int[][]{{x0, y, w0, h}, {x1, y, w1, h}, {x2, y, w2, h}};
        for (int i = 0; i < 3; i++) {
            int[] saved = OverlayPrefs.getBox(ctx, i);
            if (saved[0] < 0 || saved[1] < 0 || saved[2] <= 0 || saved[3] <= 0) {
                coords[i] = def[i];
                OverlayPrefs.setBox(ctx, i, def[i][0], def[i][1], def[i][2], def[i][3]);
            } else {
                coords[i] = saved;
            }
        }
        mode = OverlayPrefs.getMode(ctx);
    }

    /**
     * 附加三框窗口。
     * @return null=成功；否则返回错误说明（OVERLAY_PERMISSION_MISSING / OVERLAY_ADD_FAILED[...]）
     */
    String attach() {
        if (!Settings.canDrawOverlays(ctx)) {
            log("OVERLAY_PERMISSION_MISSING", "Settings.canDrawOverlays=false");
            return "OVERLAY_PERMISSION_MISSING";
        }
        if (attached) {
            refresh();
            return null;
        }
        String err = addAll();
        if (err == null) {
            attached = true;
            log("OVERLAY_ADDED", "screen=" + screenW + "x" + screenH + " mode=" + modeName() + " coords=" + summary());
        }
        return err;
    }

    void detach() {
        boolean was = attached;
        removeViewsOnly();
        attached = false;
        if (was) log("OVERLAY_REMOVED", "coords=" + summary());
    }

    /** 坐标/模式变化后重建三框窗口。 */
    void refresh() {
        if (!attached) return;
        removeViewsOnly();
        String err = addAll();
        if (err != null) {
            attached = false;
            return;
        }
        log("COORDS_APPLIED", "mode=" + modeName() + " " + summary());
    }

    private String addAll() {
        if (!Settings.canDrawOverlays(ctx)) return "OVERLAY_PERMISSION_MISSING";
        ensureDefaults();
        for (int i = 0; i < 3; i++) {
            try {
                FrameLayout v = buildCard(i);
                WindowManager.LayoutParams lp = buildParams(i);
                wm.addView(v, lp);
                views[i] = v;
            } catch (Throwable t) {
                String err = "OVERLAY_ADD_FAILED[" + NAMES[i] + "] " + t.getClass().getName() + ": " + t.getMessage();
                removeViewsOnly();
                log("OVERLAY_ADD_FAILED", err);
                return err;
            }
        }
        return null;
    }

    private void removeViewsOnly() {
        for (int i = 0; i < 3; i++) {
            if (views[i] == null) continue;
            try {
                wm.removeView(views[i]);
            } catch (Throwable ignored) {
            }
            views[i] = null;
        }
    }

    private FrameLayout buildCard(int i) {
        int[] c = coords[i];
        FrameLayout card = new FrameLayout(ctx);
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setCornerRadius(dp(6, ctx.getResources().getDisplayMetrics().density));
        int stroke = dp(2, ctx.getResources().getDisplayMetrics().density);
        if (mode == OverlayPrefs.MODE_CALIBRATE) {
            gd.setColor(CAL_FILL[i]);
            gd.setStroke(stroke, BORDER[i]);
        } else if (mode == OverlayPrefs.MODE_OPAQUE) {
            gd.setColor(OPAQUE_FILL);
            gd.setStroke(stroke, BORDER[i]);
        } else {
            gd.setColor(0x14000000);
            gd.setStroke(stroke, BORDER[i]);
        }
        card.setBackground(gd);

        TextView tv = new TextView(ctx);
        tv.setText(LABELS[i] + "\n" + c[0] + "," + c[1] + " " + c[2] + "x" + c[3]);
        tv.setTextColor(0xFFFFFFFF);
        tv.setTextSize(12f);
        tv.setGravity(Gravity.TOP | Gravity.START);
        tv.setPadding(dp(6, ctx.getResources().getDisplayMetrics().density),
                dp(4, ctx.getResources().getDisplayMetrics().density),
                dp(6, ctx.getResources().getDisplayMetrics().density),
                dp(4, ctx.getResources().getDisplayMetrics().density));
        tv.setShadowLayer(2f, 1f, 1f, 0xFF000000);
        card.addView(tv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        card.setClickable(true);
        card.setFocusable(false);
        // 消费卡片区域点击，不向底层原厂卡片穿透
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
            }
        });
        return card;
    }

    private WindowManager.LayoutParams buildParams(int i) {
        int[] c = coords[i];
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams();
        lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        lp.format = PixelFormat.TRANSLUCENT;
        lp.width = c[2];
        lp.height = c[3];
        lp.x = c[0];
        lp.y = c[1];
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
        lp.packageName = ctx.getPackageName();
        return lp;
    }

    private int dp(int v, float density) {
        return Math.round(v * density);
    }

    private void log(String event, String msg) {
        BootLog.append(ctx, "OVERLAY", event + " " + msg);
        ProbeLog log = ProbeLog.sInstance;
        if (log != null) log.writeBlock("OVERLAY/" + event, msg);
    }
}
