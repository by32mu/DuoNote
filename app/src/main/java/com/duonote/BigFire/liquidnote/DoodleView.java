package com.duonote.BigFire.liquidnote;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;

/** 图片涂鸦画布：在图片显示区域内手绘，保存时按原图分辨率合成。 */
public class DoodleView extends View {

    public interface Listener {
        void onStrokesChanged(boolean canUndo, boolean canClear);
    }

    private Bitmap bitmap;
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF imageRect = new RectF();
    private final ArrayList<Path> paths = new ArrayList<>();
    private final ArrayList<Integer> colors = new ArrayList<>();
    private final ArrayList<Float> widths = new ArrayList<>();
    private Path current;
    private float lastX;
    private float lastY;
    private int strokeColor = 0xFFE53935;
    private float strokeWidth = 8f;
    private Listener listener;

    public DoodleView(Context context) {
        super(context);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setBitmap(Bitmap b) {
        bitmap = b;
        updateImageRect();
        invalidate();
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void setStrokeColor(int color) {
        strokeColor = color;
    }

    public void setStrokeWidth(float px) {
        strokeWidth = Math.max(1f, px);
    }

    public boolean hasStrokes() {
        return !paths.isEmpty();
    }

    public void undo() {
        if (paths.isEmpty()) {
            return;
        }
        int i = paths.size() - 1;
        paths.remove(i);
        colors.remove(i);
        widths.remove(i);
        invalidate();
        notifyChanged();
    }

    public void clear() {
        if (paths.isEmpty()) {
            return;
        }
        paths.clear();
        colors.clear();
        widths.clear();
        current = null;
        invalidate();
        notifyChanged();
    }

    private void notifyChanged() {
        if (listener != null) {
            listener.onStrokesChanged(hasStrokes(), hasStrokes());
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateImageRect();
    }

    private void updateImageRect() {
        int w = getWidth();
        int h = getHeight();
        if (bitmap == null || w <= 0 || h <= 0) {
            imageRect.setEmpty();
            return;
        }
        float pad = 12f * getResources().getDisplayMetrics().density;
        float aw = Math.max(1f, w - pad * 2);
        float ah = Math.max(1f, h - pad * 2);
        float scale = Math.min(aw / bitmap.getWidth(), ah / bitmap.getHeight());
        float dw = bitmap.getWidth() * scale;
        float dh = bitmap.getHeight() * scale;
        float l = (w - dw) / 2f;
        float t = (h - dh) / 2f;
        imageRect.set(l, t, l + dw, t + dh);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (bitmap == null || imageRect.isEmpty()) {
            return;
        }
        canvas.save();
        canvas.clipRect(imageRect);
        canvas.drawBitmap(bitmap, null, imageRect, bitmapPaint);
        for (int i = 0; i < paths.size(); i++) {
            strokePaint.setColor(colors.get(i));
            strokePaint.setStrokeWidth(widths.get(i));
            canvas.drawPath(paths.get(i), strokePaint);
        }
        canvas.restore();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (bitmap == null || imageRect.isEmpty()) {
            return false;
        }
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!imageRect.contains(x, y)) {
                    return false;
                }
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                current = new Path();
                current.moveTo(x, y);
                current.lineTo(x + 0.01f, y);
                lastX = x;
                lastY = y;
                paths.add(current);
                colors.add(strokeColor);
                widths.add(strokeWidth);
                invalidate();
                notifyChanged();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (current != null) {
                    float cx = clamp(x, imageRect.left, imageRect.right);
                    float cy = clamp(y, imageRect.top, imageRect.bottom);
                    float mx = (lastX + cx) / 2f;
                    float my = (lastY + cy) / 2f;
                    current.quadTo(lastX, lastY, mx, my);
                    lastX = cx;
                    lastY = cy;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (current != null) {
                    current.lineTo(lastX, lastY);
                    current = null;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                current = null;
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    private static float clamp(float v, float min, float max) {
        return v < min ? min : Math.min(v, max);
    }

    /** 按原图分辨率合成涂鸦结果；调用方负责回收原图与返回的位图。 */
    public Bitmap export() {
        if (bitmap == null || imageRect.isEmpty()) {
            return null;
        }
        int bw = bitmap.getWidth();
        int bh = bitmap.getHeight();
        Bitmap out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        canvas.drawBitmap(bitmap, 0, 0, null);
        if (!paths.isEmpty()) {
            float sx = bw / imageRect.width();
            canvas.save();
            canvas.scale(sx, sx);
            canvas.translate(-imageRect.left, -imageRect.top);
            canvas.clipRect(imageRect);
            for (int i = 0; i < paths.size(); i++) {
                strokePaint.setColor(colors.get(i));
                strokePaint.setStrokeWidth(widths.get(i));
                canvas.drawPath(paths.get(i), strokePaint);
            }
            canvas.restore();
        }
        return out;
    }
}
