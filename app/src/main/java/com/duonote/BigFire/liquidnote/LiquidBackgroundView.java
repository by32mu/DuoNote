package com.duonote.BigFire.liquidnote;

import com.duonote.BigFire.R;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

/**
 * 液态背景：基础渐变 + 多个缓慢漂移的柔性色团。
 * 色团用径向渐变绘制，边缘天然柔和，无需实时模糊，功耗低。
 */
public class LiquidBackgroundView extends View {

    private static final class Blob {
        float baseX, baseY;      // 静息位置（相对宽高）
        float travelX, travelY;  // 漂移幅度
        float radius;            // 半径（相对宽度）
        float speedX, speedY;    // 角速度
        float phase;
        int color;
        RadialGradient shader;
    }

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint blobPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Blob[] blobs = new Blob[4];
    private final long startTime = SystemClock.uptimeMillis();

    private LinearGradient bgShader;
    private int width, height;
    private boolean night;
    /** 0 液态渐变；1 正常黑白（跟随系统深浅色自动切换）。 */
    private int skin;

    public LiquidBackgroundView(Context context) {
        this(context, null);
    }

    public LiquidBackgroundView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;

        int alpha = night ? 176 : 120;
        blobs[0] = blob(0.22f, 0.20f, 0.20f, 0.12f, 0.62f, 0.00017f, 0.00011f, 0f,
                withAlpha(ContextCompat.getColor(context, R.color.ln_blob_violet), alpha));
        blobs[1] = blob(0.86f, 0.32f, 0.16f, 0.14f, 0.54f, 0.00013f, 0.00019f, 1.7f,
                withAlpha(ContextCompat.getColor(context, R.color.ln_blob_blue), alpha));
        blobs[2] = blob(0.72f, 0.82f, 0.18f, 0.10f, 0.50f, 0.00015f, 0.00013f, 3.4f,
                withAlpha(ContextCompat.getColor(context, R.color.ln_blob_pink), (int) (alpha * 0.85f)));
        blobs[3] = blob(0.12f, 0.86f, 0.16f, 0.12f, 0.46f, 0.00011f, 0.00016f, 5.1f,
                withAlpha(ContextCompat.getColor(context, R.color.ln_blob_mint), alpha));
    }

    private static Blob blob(float bx, float by, float tx, float ty, float r,
                             float sx, float sy, float phase, int color) {
        Blob b = new Blob();
        b.baseX = bx;
        b.baseY = by;
        b.travelX = tx;
        b.travelY = ty;
        b.radius = r;
        b.speedX = sx;
        b.speedY = sy;
        b.phase = phase;
        b.color = color;
        return b;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
    }

    /** 切换背景皮肤：0 液态、1 正常黑白（黑/白由系统深浅色决定）。 */
    public void setSkin(int mode) {
        // 兼容旧值：2（柔黑）并入「正常黑白」
        if (mode == 2) {
            mode = 1;
        }
        if (skin == mode) {
            return;
        }
        skin = mode;
        buildBackground();
        invalidate();
    }

    private void buildBackground() {
        if (width == 0 || height == 0) {
            return;
        }
        int top;
        int bottom;
        if (skin == 1) {
            // 正常黑白：纯色。浅色用柔和暖纸色，深色用宿主 page_bg；
            // 渐变更会在长屏上形成一条条横向色带。
            int flat = ContextCompat.getColor(getContext(), R.color.ln_paper_bg);
            top = flat;
            bottom = flat;
            bgPaint.setShader(null);
            bgPaint.setColor(flat);
            return;
        } else {
            top = ContextCompat.getColor(getContext(), R.color.ln_bg_top);
            bottom = ContextCompat.getColor(getContext(), R.color.ln_bg_bottom);
        }
        bgShader = new LinearGradient(0, 0, w(0.4f), height,
                top, bottom, Shader.TileMode.CLAMP);
        bgPaint.setShader(bgShader);
    }

    private float w(float ratio) {
        return width * ratio;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        width = w;
        height = h;
        buildBackground();
        for (Blob b : blobs) {
            float r = Math.max(1f, b.radius * w);
            b.shader = new RadialGradient(0, 0, r, b.color, 0x00000000, Shader.TileMode.CLAMP);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (width == 0 || height == 0) {
            return;
        }
        canvas.drawRect(0, 0, width, height, bgPaint);
        if (skin != 0) {
            // 纯色皮肤不做色团动画，省电也不再触发重绘
            return;
        }
        long t = SystemClock.uptimeMillis() - startTime;
        float seconds = t / 1000f;
        for (Blob b : blobs) {
            float x = width * (b.baseX + b.travelX * (float) Math.sin(seconds * b.speedX * 1000f + b.phase));
            float y = height * (b.baseY + b.travelY * (float) Math.cos(seconds * b.speedY * 1000f + b.phase * 1.3f));
            blobPaint.setShader(b.shader);
            canvas.save();
            canvas.translate(x, y);
            canvas.drawCircle(0, 0, Math.max(1f, b.radius * width), blobPaint);
            canvas.restore();
        }
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
    }
}
