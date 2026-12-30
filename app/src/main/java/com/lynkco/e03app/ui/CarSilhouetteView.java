package com.lynkco.e03app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import com.lynkco.e03app.R;

/**
 * 主界面车辆状态卡的本地车模剪影（SDD 10.4）：
 * 纯 Canvas 绘制的俯视车身 + 地面光环，不加载图片/网络资源，仅作视觉承载，不拦截触摸。
 */
public class CarSilhouetteView extends View {
    private final Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glassPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wheelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bodyRect = new RectF();
    private final RectF glassRect = new RectF();
    private final RectF wheelRect = new RectF();
    private final RectF ringRect = new RectF();
    private final Path windowPath = new Path();
    private final int accentColor;

    public CarSilhouetteView(Context context) {
        this(context, null);
    }

    public CarSilhouetteView(Context context, AttributeSet attrs) {
        super(context, attrs);
        accentColor = context.getColor(R.color.accent);
        bodyPaint.setColor(0xFF171C25);
        outlinePaint.setStyle(Paint.Style.STROKE);
        outlinePaint.setStrokeWidth(dp(1.2f));
        outlinePaint.setColor(alpha(accentColor, 0x55));
        glassPaint.setColor(0xFF090B10);
        wheelPaint.setColor(0xFF232A36);
        lightPaint.setColor(alpha(context.getColor(R.color.ink), 0x8C));
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(dp(1f));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float width = getWidth() - getPaddingLeft() - getPaddingRight();
        float height = getHeight() - getPaddingTop() - getPaddingBottom();
        if (width <= 0f || height <= 0f) {
            return;
        }
        float cx = getPaddingLeft() + width / 2f;
        float cy = getPaddingTop() + height / 2f;

        drawStage(canvas, cx, cy, width, height);

        float carLength = Math.min(height * 0.82f, width * 1.18f);
        float carWidth = carLength * 0.44f;
        if (carLength < dp(48f) || carWidth < dp(20f)) {
            return;
        }
        float top = cy - carLength / 2f;
        float left = cx - carWidth / 2f;

        drawWheels(canvas, carLength, carWidth, top, left);

        bodyRect.set(left, top, left + carWidth, top + carLength);
        canvas.drawRoundRect(bodyRect, carWidth * 0.28f, carWidth * 0.28f, bodyPaint);
        canvas.drawRoundRect(bodyRect, carWidth * 0.28f, carWidth * 0.28f, outlinePaint);

        // 前挡风：上宽下窄的梯形
        windowPath.reset();
        windowPath.moveTo(cx - carWidth * 0.30f, top + carLength * 0.19f);
        windowPath.lineTo(cx + carWidth * 0.30f, top + carLength * 0.19f);
        windowPath.lineTo(cx + carWidth * 0.34f, top + carLength * 0.33f);
        windowPath.lineTo(cx - carWidth * 0.34f, top + carLength * 0.33f);
        windowPath.close();
        canvas.drawPath(windowPath, glassPaint);

        // 后窗
        windowPath.reset();
        windowPath.moveTo(cx - carWidth * 0.33f, top + carLength * 0.66f);
        windowPath.lineTo(cx + carWidth * 0.33f, top + carLength * 0.66f);
        windowPath.lineTo(cx + carWidth * 0.29f, top + carLength * 0.79f);
        windowPath.lineTo(cx - carWidth * 0.29f, top + carLength * 0.79f);
        windowPath.close();
        canvas.drawPath(windowPath, glassPaint);

        // 车顶
        glassRect.set(cx - carWidth * 0.30f, top + carLength * 0.35f,
                cx + carWidth * 0.30f, top + carLength * 0.64f);
        canvas.drawRoundRect(glassRect, carWidth * 0.12f, carWidth * 0.12f, bodyPaint);
        canvas.drawRoundRect(glassRect, carWidth * 0.12f, carWidth * 0.12f, outlinePaint);

        drawLights(canvas, carWidth, carLength, top, left);
    }

    private void drawStage(Canvas canvas, float cx, float cy, float width, float height) {
        float radius = Math.max(width, height) * 0.62f;
        glowPaint.setShader(new RadialGradient(cx, cy, radius,
                alpha(accentColor, 0x1F), Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, glowPaint);

        ringPaint.setColor(alpha(accentColor, 0x1A));
        ringRect.set(cx - width * 0.40f, cy - height * 0.34f,
                cx + width * 0.40f, cy + height * 0.34f);
        canvas.drawOval(ringRect, ringPaint);
        ringPaint.setColor(alpha(accentColor, 0x0F));
        ringRect.set(cx - width * 0.46f, cy - height * 0.42f,
                cx + width * 0.46f, cy + height * 0.42f);
        canvas.drawOval(ringRect, ringPaint);
    }

    private void drawWheels(Canvas canvas, float carLength, float carWidth,
                            float top, float left) {
        float wheelWidth = carWidth * 0.16f;
        float wheelHeight = carLength * 0.15f;
        float radius = wheelWidth * 0.45f;
        float frontTop = top + carLength * 0.16f;
        float rearTop = top + carLength * 0.66f;
        float leftWheel = left - wheelWidth * 0.55f;
        float rightWheel = left + carWidth - wheelWidth * 0.45f;
        wheelRect.set(leftWheel, frontTop, leftWheel + wheelWidth, frontTop + wheelHeight);
        canvas.drawRoundRect(wheelRect, radius, radius, wheelPaint);
        wheelRect.set(rightWheel, frontTop, rightWheel + wheelWidth, frontTop + wheelHeight);
        canvas.drawRoundRect(wheelRect, radius, radius, wheelPaint);
        wheelRect.set(leftWheel, rearTop, leftWheel + wheelWidth, rearTop + wheelHeight);
        canvas.drawRoundRect(wheelRect, radius, radius, wheelPaint);
        wheelRect.set(rightWheel, rearTop, rightWheel + wheelWidth, rearTop + wheelHeight);
        canvas.drawRoundRect(wheelRect, radius, radius, wheelPaint);
    }

    private void drawLights(Canvas canvas, float carWidth, float carLength,
                            float top, float left) {
        float lampWidth = carWidth * 0.18f;
        float lampHeight = carLength * 0.022f;
        float radius = lampHeight;
        float lampTop = top + carLength * 0.075f;
        wheelRect.set(left + carWidth * 0.14f, lampTop,
                left + carWidth * 0.14f + lampWidth, lampTop + lampHeight);
        canvas.drawRoundRect(wheelRect, radius, radius, lightPaint);
        wheelRect.set(left + carWidth * 0.86f - lampWidth, lampTop,
                left + carWidth * 0.86f, lampTop + lampHeight);
        canvas.drawRoundRect(wheelRect, radius, radius, lightPaint);

        // 后视镜
        float mirrorWidth = carWidth * 0.14f;
        float mirrorHeight = carLength * 0.028f;
        float mirrorTop = top + carLength * 0.205f;
        wheelRect.set(left - mirrorWidth * 0.75f, mirrorTop,
                left + mirrorWidth * 0.25f, mirrorTop + mirrorHeight);
        canvas.drawRoundRect(wheelRect, radius, radius, bodyPaint);
        wheelRect.set(left + carWidth - mirrorWidth * 0.25f, mirrorTop,
                left + carWidth + mirrorWidth * 0.75f, mirrorTop + mirrorHeight);
        canvas.drawRoundRect(wheelRect, radius, radius, bodyPaint);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private static int alpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }
}
