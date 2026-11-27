package com.duonote.BigFire;

import android.graphics.Typeface;
import android.text.Editable;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.CharacterStyle;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;

import java.util.function.Predicate;

/**
 * 选中文字的格式操作：加粗 / 斜体 / 下划线 / 删除线 / 字号 / 前置插入。
 * 加粗用 BoldSpan（bold + 伪粗体），斜体用 StyleSpan；下划线、删除线用对应 Span；
 * 字号用 AbsoluteSizeSpan（像素）。切换时把选区外的部分原样保留（拆分 span），避免误伤相邻格式。
 */
public final class Formatter {

    private Formatter() {
    }

    private interface Copy<T> {
        T make(T src);
    }

    private static <T extends CharacterStyle> void toggle(Editable ed, int s, int e,
                                                          Class<T> cls, Predicate<T> match,
                                                          T newSpan, Copy<T> copy) {
        if (s == e) {
            return;
        }
        T[] spans = ed.getSpans(s, e, cls);
        boolean covered = false;
        for (T sp : spans) {
            if (!match.test(sp)) {
                continue;
            }
            int ss = ed.getSpanStart(sp);
            int ee = ed.getSpanEnd(sp);
            if (ss <= s && ee >= e) {
                covered = true;
            }
            ed.removeSpan(sp);
            if (ss < s) {
                ed.setSpan(copy.make(sp), ss, s, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (ee > e) {
                ed.setSpan(copy.make(sp), e, ee, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        if (!covered) {
            ed.setSpan(newSpan, s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    public static void toggleBold(Editable ed, int s, int e) {
        toggle(ed, s, e, StyleSpan.class,
                sp -> (sp.getStyle() & Typeface.BOLD) == Typeface.BOLD,
                new BoldSpan(),
                sp -> new BoldSpan(sp.getStyle()));
    }

    public static void toggleItalic(Editable ed, int s, int e) {
        toggle(ed, s, e, StyleSpan.class,
                sp -> (sp.getStyle() & Typeface.ITALIC) == Typeface.ITALIC,
                new StyleSpan(Typeface.ITALIC),
                sp -> sp instanceof BoldSpan
                        ? new BoldSpan(sp.getStyle())
                        : new StyleSpan(sp.getStyle()));
    }

    public static void toggleUnderline(Editable ed, int s, int e) {
        toggle(ed, s, e, UnderlineSpan.class, sp -> true, new UnderlineSpan(), sp -> new UnderlineSpan());
    }

    public static void toggleStrikethrough(Editable ed, int s, int e) {
        toggle(ed, s, e, StrikethroughSpan.class, sp -> true, new StrikethroughSpan(), sp -> new StrikethroughSpan());
    }

    /** 设置选区字号（px）。选区外若已有字号则保留。 */
    public static void applyFontSizePx(Editable ed, int s, int e, int px) {
        if (s == e) {
            return;
        }
        AbsoluteSizeSpan[] spans = ed.getSpans(s, e, AbsoluteSizeSpan.class);
        for (AbsoluteSizeSpan sp : spans) {
            int ss = ed.getSpanStart(sp);
            int ee = ed.getSpanEnd(sp);
            int oldPx = sp.getDip() ? (int) (sp.getSize() * 1f) : sp.getSize();
            ed.removeSpan(sp);
            if (ss < s) {
                ed.setSpan(new AbsoluteSizeSpan(oldPx, false), ss, s, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (ee > e) {
                ed.setSpan(new AbsoluteSizeSpan(oldPx, false), e, ee, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        ed.setSpan(new AbsoluteSizeSpan(px, false), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** 读取选区覆盖的字号（px），无则返回 -1。density 用于 dip→px 换算。 */
    public static int currentFontSizePx(Editable ed, int s, int e, float density) {
        AbsoluteSizeSpan[] spans = ed.getSpans(s, e, AbsoluteSizeSpan.class);
        for (AbsoluteSizeSpan sp : spans) {
            if (ed.getSpanStart(sp) <= s && ed.getSpanEnd(sp) >= e) {
                return sp.getDip() ? (int) (sp.getSize() * density) : sp.getSize();
            }
        }
        return -1;
    }

    public static boolean coversBold(Editable ed, int s, int e) {
        return coversStyle(ed, s, e, Typeface.BOLD);
    }

    public static boolean coversItalic(Editable ed, int s, int e) {
        return coversStyle(ed, s, e, Typeface.ITALIC);
    }

    private static boolean coversStyle(Editable ed, int s, int e, int style) {
        for (StyleSpan sp : ed.getSpans(s, e, StyleSpan.class)) {
            if ((sp.getStyle() & style) == style
                    && ed.getSpanStart(sp) <= s && ed.getSpanEnd(sp) >= e) {
                return true;
            }
        }
        return false;
    }

    public static <T> boolean covers(Editable ed, int s, int e, Class<T> cls) {
        for (T sp : ed.getSpans(s, e, cls)) {
            if (ed.getSpanStart(sp) <= s && ed.getSpanEnd(sp) >= e) {
                return true;
            }
        }
        return false;
    }
}
