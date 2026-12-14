package com.duonote.BigFire.liquidnote;

import com.duonote.BigFire.R;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.text.Editable;
import android.text.Layout;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewOutlineProvider;
import android.widget.OverScroller;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatEditText;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;

/**
 * 稿纸输入框：双列对照时在每行文字下方画横格线，两栏行高一致便于逐行比对。
 */
public class RuledEditText extends AppCompatEditText {

    public interface OnSelectionChangedListener {
        void onSelectionChanged(int selStart, int selEnd);
    }

    /** 点在正文内嵌图片上：span 为命中的图片，点空白处时为 null。 */
    public interface OnImageTapListener {
        void onImageTap(RuledEditText view, NoteImageSpan span);
    }

    /** 触发惯性滚动的最小手指速度（px/s）。 */
    private static final int MIN_FLING_VELOCITY = 900;

    private final Paint rulePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean ruled;
    private boolean fillEmpty = true;
    private OnSelectionChangedListener selListener;
    private OnImageTapListener imageTapListener;
    private float tapDownX;
    private float tapDownY;
    private boolean tapCandidate;
    private int touchSlop;
    private float cornerRadius;

    /** 只读滚动模式：接管触摸，手势拖动 + 松手惯性滚动。 */
    private boolean scrollOnly;
    private OverScroller flingScroller;
    private VelocityTracker velocityTracker;
    private float lastTouchY;

    private final Runnable flingRunner = new Runnable() {
        @Override
        public void run() {
            if (flingScroller != null && flingScroller.computeScrollOffset()) {
                scrollTo(0, flingScroller.getCurrY());
                ViewCompat.postOnAnimation(RuledEditText.this, this);
            }
        }
    };

    public RuledEditText(Context context) {
        this(context, null);
    }

    public RuledEditText(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        rulePaint.setColor(ContextCompat.getColor(context, R.color.ln_rule_line));
        rulePaint.setStrokeWidth(getResources().getDisplayMetrics().density);
        // 不要任何滚动条：滚动条会占掉右侧内边距，还会在获得焦点时画出一条蓝线
        setVerticalScrollBarEnabled(false);
        setHorizontalScrollBarEnabled(false);
        setScrollBarStyle(SCROLLBARS_INSIDE_OVERLAY);
        // 无背景的输入框获得焦点时，系统/MIUI 会在底部画一条聚焦高亮线，这里关掉
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            setDefaultFocusHighlightEnabled(false);
        }
        // 按卡片圆角裁剪文字，滚动时不会溢出到圆角外面
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                if (cornerRadius <= 0) {
                    cornerRadius = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 22f,
                            getResources().getDisplayMetrics());
                }
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cornerRadius);
            }
        });
    }

    public void setRuled(boolean enabled) {
        if (ruled != enabled) {
            ruled = enabled;
            invalidate();
        }
    }

    /** true：空白区域也铺满横线；false：只在实际回车产生的行下方画线。 */
    public void setFillEmpty(boolean fill) {
        if (fillEmpty != fill) {
            fillEmpty = fill;
            invalidate();
        }
    }

    public void setOnSelectionChangedListener(OnSelectionChangedListener l) {
        this.selListener = l;
    }

    public void setOnImageTapListener(OnImageTapListener l) {
        this.imageTapListener = l;
    }


    @Override
    protected void onSelectionChanged(int selStart, int selEnd) {
        super.onSelectionChanged(selStart, selEnd);
        if (selListener != null) {
            selListener.onSelectionChanged(selStart, selEnd);
        }
    }

    /** true：只读滚动模式，触摸只负责滚动与惯性，不再处理光标选词。 */
    public void setScrollOnly(boolean only) {
        if (scrollOnly != only) {
            scrollOnly = only;
            abortFling();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!scrollOnly) {
            // 编辑态：保留原有的光标/选词处理，仅在抬手时补一次惯性滚动
            trackFling(event);
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                tapDownX = event.getX();
                tapDownY = event.getY();
                tapCandidate = imageTapListener != null;
            }
            boolean handled = super.onTouchEvent(event);
            if (action == MotionEvent.ACTION_UP && tapCandidate && imageTapListener != null) {
                tapCandidate = false;
                float dx = event.getX() - tapDownX;
                float dy = event.getY() - tapDownY;
                if (touchSlop <= 0) {
                    touchSlop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                }
                if (dx * dx + dy * dy <= touchSlop * touchSlop) {
                    imageTapListener.onImageTap(this, findImageAt(event.getX(), event.getY()));
                }
            } else if (action == MotionEvent.ACTION_CANCEL) {
                tapCandidate = false;
            }
            return handled;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                abortFling();
                if (velocityTracker == null) {
                    velocityTracker = VelocityTracker.obtain();
                }
                velocityTracker.clear();
                velocityTracker.addMovement(event);
                lastTouchY = event.getY();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (velocityTracker != null) {
                    velocityTracker.addMovement(event);
                }
                float y = event.getY();
                int dy = (int) (lastTouchY - y);
                lastTouchY = y;
                if (dy != 0) {
                    scrollByClamped(dy);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (velocityTracker != null) {
                    velocityTracker.addMovement(event);
                    velocityTracker.computeCurrentVelocity(1000);
                    float vy = velocityTracker.getYVelocity();
                    velocityTracker.recycle();
                    velocityTracker = null;
                    if (Math.abs(vy) > MIN_FLING_VELOCITY) {
                        startFling(-(int) vy);
                    }
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (velocityTracker != null) {
                    velocityTracker.recycle();
                    velocityTracker = null;
                }
                return true;
            default:
                return true;
        }
    }

    /** 按触摸点找命中的内嵌图片；只在图片自身的行高与横向范围内才算命中。 */
    private NoteImageSpan findImageAt(float x, float y) {
        Editable text = getText();
        Layout layout = getLayout();
        if (text == null || layout == null) {
            return null;
        }
        // 触摸坐标 → 布局内容坐标（TextView 绘制时平移了内边距）
        float lx = x + getScrollX() - getCompoundPaddingLeft();
        float ly = y + getScrollY() - getExtendedPaddingTop();
        NoteImageSpan[] spans = text.getSpans(0, text.length(), NoteImageSpan.class);
        for (NoteImageSpan span : spans) {
            int s = text.getSpanStart(span);
            int e = text.getSpanEnd(span);
            if (s < 0 || e <= s) {
                continue;
            }
            int line = layout.getLineForOffset(s);
            if (ly < layout.getLineTop(line) || ly > layout.getLineBottom(line)) {
                continue;
            }
            float left = layout.getPrimaryHorizontal(s);
            float right = layout.getPrimaryHorizontal(e);
            if (right <= left) {
                // 段落末尾等情况下取图片实际绘制宽度兜底
                right = left + span.getDrawable().getBounds().width();
            }
            if (lx >= left && lx <= right) {
                return span;
            }
        }
        return null;
    }

    /** 编辑态下跟踪抬手速度；父类仍照常处理拖动与选词。 */
    private void trackFling(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                abortFling();
                if (velocityTracker == null) {
                    velocityTracker = VelocityTracker.obtain();
                }
                velocityTracker.clear();
                velocityTracker.addMovement(event);
                break;
            case MotionEvent.ACTION_MOVE:
                if (velocityTracker != null) {
                    velocityTracker.addMovement(event);
                }
                break;
            case MotionEvent.ACTION_UP:
                if (velocityTracker != null) {
                    velocityTracker.addMovement(event);
                    velocityTracker.computeCurrentVelocity(1000);
                    float vy = velocityTracker.getYVelocity();
                    velocityTracker.recycle();
                    velocityTracker = null;
                    if (Math.abs(vy) > MIN_FLING_VELOCITY) {
                        startFling(-(int) vy);
                    }
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                if (velocityTracker != null) {
                    velocityTracker.recycle();
                    velocityTracker = null;
                }
                break;
            default:
                break;
        }
    }

    private void scrollByClamped(int dy) {
        int maxY = maxScrollY();
        int target = Math.min(Math.max(getScrollY() + dy, 0), maxY);
        scrollTo(getScrollX(), target);
    }

    private int maxScrollY() {
        return Math.max(0, computeVerticalScrollRange() - computeVerticalScrollExtent());
    }

    private void startFling(int velocityY) {
        int maxY = maxScrollY();
        if (maxY <= 0) {
            return;
        }
        if (flingScroller == null) {
            flingScroller = new OverScroller(getContext());
        }
        abortFling();
        flingScroller.fling(0, getScrollY(), 0, velocityY, 0, 0, 0, maxY);
        ViewCompat.postOnAnimation(this, flingRunner);
    }

    private void abortFling() {
        if (flingScroller != null && !flingScroller.isFinished()) {
            flingScroller.abortAnimation();
        }
        removeCallbacks(flingRunner);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (ruled) {
            drawRules(canvas);
        }
        super.onDraw(canvas);
    }

    private void drawRules(Canvas canvas) {
        CharSequence text = getText();
        Layout layout = getLayout();
        if (text == null || text.length() == 0 || layout == null) {
            return;
        }
        int count = layout.getLineCount();
        if (count <= 0) {
            return;
        }
        // 横线间距按正常文字行高算，不能用第 0 行：行首插入图片后那一行会变得很高
        Paint.FontMetricsInt fm = getPaint().getFontMetricsInt();
        int spacing = fm.descent - fm.ascent
                + Math.round(getLineSpacingExtra() * getLineSpacingMultiplier());
        if (spacing <= 0) {
            return;
        }

        // onDraw 收到的 canvas 已经被 View.draw() 按 -scrollY 平移过，文字也画在这套
        // 「内容坐标系」里（TextView 内部只加 padding，不再减 scrollY）。
        // 因此横线必须同样用内容坐标绘制：若再减一次 scrollY，滚动后横线就会整体上移
        // scrollY，与文字逐行错开——文本越多、滚得越深，偏差越大。
        int padTop = getExtendedPaddingTop();
        int left = getCompoundPaddingLeft();
        int right = getWidth() - getCompoundPaddingRight();
        int scrollY = getScrollY();
        int visibleTop = scrollY - spacing;
        int visibleBottom = scrollY + getHeight() + spacing;

        if (!fillEmpty) {
            // 只按手动回车画线：自动换行不产生横线
            for (int i = 0; i < text.length(); i++) {
                if (text.charAt(i) != '\n') {
                    continue;
                }
                int line = layout.getLineForOffset(i);
                int y = padTop + layout.getLineBottom(line);
                if (y < visibleTop || y > visibleBottom) {
                    continue;
                }
                canvas.drawLine(left, y, right, y, rulePaint);
            }
            return;
        }

        for (int i = 0; i < count; i++) {
            int y = padTop + layout.getLineBottom(i);
            if (y < visibleTop || y > visibleBottom) {
                continue;
            }
            canvas.drawLine(left, y, right, y, rulePaint);
        }
        // 文字下方空白区域继续延伸横线，保持整页稿纸感。
        // 终点也要用内容坐标（scrollY + 视口高度），否则滚动后延伸线会停在视口中间。
        int lastY = padTop + layout.getLineBottom(count - 1);
        int limit = scrollY + getHeight() - getPaddingBottom();
        for (int y = lastY + spacing; y < limit; y += spacing) {
            canvas.drawLine(left, y, right, y, rulePaint);
        }
    }
}
