package com.lynkco.e03app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.lynkco.e03app.R;
import com.lynkco.e03app.car.DriveLockPolicy;

/**
 * S2-6 行车锁定遮罩（SDD 5.1.1/5.1.3）：半透明遮罩 + 锁图标 + 两行文案；
 * 显隐与文案统一取 {@link DriveLockPolicy#resolve(Float)}；可见时拦截全部触摸。
 */
public class LockMaskView extends FrameLayout {
    private final TextView titleView;
    private final TextView subtitleView;

    public LockMaskView(Context context) {
        this(context, null);
    }

    public LockMaskView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setBackgroundResource(R.drawable.bg_lock_mask);
        setClickable(true);
        setFocusable(true);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        LayoutParams contentParams = new LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        contentParams.gravity = Gravity.CENTER;
        content.setLayoutParams(contentParams);

        LockIconView icon = new LockIconView(context);
        content.addView(icon, new LinearLayout.LayoutParams(dp(44), dp(44)));

        titleView = new TextView(context);
        titleView.setTextColor(context.getColor(R.color.ink));
        titleView.setTextSize(20f);
        titleView.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        titleParams.topMargin = dp(8);
        content.addView(titleView, titleParams);

        subtitleView = new TextView(context);
        subtitleView.setTextColor(context.getColor(R.color.dim));
        subtitleView.setTextSize(15f);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subtitleParams.topMargin = dp(4);
        content.addView(subtitleView, subtitleParams);

        addView(content);
        setVisibility(GONE);
    }

    /** 按锁定状态显示/隐藏遮罩并更新文案；未锁定时隐藏且不拦截触摸。 */
    public void applyState(DriveLockPolicy.State state) {
        if (state == null || !state.locked) {
            if (getVisibility() != GONE) {
                setVisibility(GONE);
            }
            return;
        }
        titleView.setText(state.title);
        subtitleView.setText(state.subtitle);
        setContentDescription(state.title + "，" + state.subtitle);
        if (getVisibility() != VISIBLE) {
            setVisibility(VISIBLE);
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return getVisibility() == VISIBLE;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return getVisibility() == VISIBLE;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** 自绘锁图标：锁体圆角矩形 + 半圆锁梁 + 钥匙孔（本地绘制，无图片/网络资源）。 */
    private static final class LockIconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        LockIconView(Context context) {
            super(context);
            paint.setColor(context.getColor(R.color.ink));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float bodyW = w * 0.64f;
            float bodyH = h * 0.50f;
            float left = (w - bodyW) / 2f;
            float top = h * 0.42f;
            float radius = w * 0.08f;
            paint.setStyle(Paint.Style.FILL);
            canvas.drawRoundRect(new RectF(left, top, left + bodyW, top + bodyH),
                    radius, radius, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(w * 0.09f);
            RectF arc = new RectF(w * 0.26f, h * 0.10f, w * 0.74f, h * 0.60f);
            canvas.drawArc(arc, 180f, 180f, false, paint);
            paint.setColor(getContext().getColor(R.color.bg));
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(w / 2f, top + bodyH / 2f, w * 0.07f, paint);
        }
    }
}

