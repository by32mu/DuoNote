package com.duonote.BigFire.liquidnote;

import android.graphics.Typeface;
import android.text.Html;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;

/**
 * 富文本持久化：
 * - 有格式（加粗/斜体/下划线/删除线/字号）时存成 HTML；
 * - 纯文本保持原样，旧笔记与 WebDAV .txt 完全兼容；
 * - 加载时 HTML 还原为 Spanned，纯文本原样返回（不做实体解码，避免改动用户原文）。
 */
public final class RichText {

    private RichText() {
    }

    /** 是否含有需要持久化的格式 span。 */
    public static boolean hasFormatting(CharSequence cs) {
        if (!(cs instanceof Spanned)) {
            return false;
        }
        Spanned sp = (Spanned) cs;
        int len = sp.length();
        if (len == 0) {
            return false;
        }
        return sp.getSpans(0, len, StyleSpan.class).length > 0
                || sp.getSpans(0, len, UnderlineSpan.class).length > 0
                || sp.getSpans(0, len, StrikethroughSpan.class).length > 0
                || sp.getSpans(0, len, AbsoluteSizeSpan.class).length > 0;
    }

    /** 存储形态：有格式转 HTML，否则原样纯文本。 */
    public static String toStored(CharSequence cs) {
        if (cs == null) {
            return "";
        }
        if (cs instanceof Spanned && hasFormatting(cs)) {
            try {
                return Html.toHtml((Spanned) cs, Html.TO_HTML_PARAGRAPH_LINES_CONSECUTIVE);
            } catch (Throwable ignored) {
                return cs.toString();
            }
        }
        return cs.toString();
    }

    /** 存储形态是否为 HTML（我们写出的 HTML 一定以 < 开头）。 */
    public static boolean isHtml(String s) {
        if (s == null) {
            return false;
        }
        int i = 0;
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
            i++;
        }
        return i < s.length() && s.charAt(i) == '<';
    }

    /** 从存储形态还原成可显示的 Spanned。纯文本原样返回。 */
    public static Spanned fromStored(String s) {
        if (s == null || s.isEmpty()) {
            return new SpannableString("");
        }
        if (isHtml(s)) {
            try {
                Spanned r = Html.fromHtml(s, Html.FROM_HTML_MODE_COMPACT);
                return r == null ? new SpannableString(s) : strengthenBold(r);
            } catch (Throwable ignored) {
                return new SpannableString(s);
            }
        }
        return new SpannableString(s);
    }

    /** 重新加载时把系统加粗换成「加黑加粗」，保持和编辑时一致的粗度。 */
    private static Spanned strengthenBold(Spanned src) {
        SpannableStringBuilder out = new SpannableStringBuilder(src);
        for (StyleSpan sp : out.getSpans(0, out.length(), StyleSpan.class)) {
            if (sp instanceof BoldSpan || (sp.getStyle() & Typeface.BOLD) == 0) {
                continue;
            }
            int s = out.getSpanStart(sp);
            int e = out.getSpanEnd(sp);
            int flags = out.getSpanFlags(sp);
            out.removeSpan(sp);
            out.setSpan(new BoldSpan(sp.getStyle()), s, e, flags);
        }
        return out;
    }

    /** 存储形态对应的纯文本（用于分享 / 预览 / 搜索 / 标题）。 */
    public static String toPlain(String stored) {
        if (stored == null || stored.isEmpty()) {
            return "";
        }
        if (!isHtml(stored)) {
            return stored;
        }
        CharSequence cs = fromStored(stored);
        return cs == null ? "" : cs.toString();
    }

    /** 合并两段带格式内容，保留各自 span，中间按需补一个换行。 */
    public static CharSequence merge(CharSequence left, CharSequence right) {
        boolean lEmpty = left == null || left.length() == 0;
        boolean rEmpty = right == null || right.length() == 0;
        if (lEmpty && rEmpty) {
            return "";
        }
        if (lEmpty) {
            return right;
        }
        if (rEmpty) {
            return left;
        }
        if (left.charAt(left.length() - 1) == '\n') {
            return TextUtils.concat(left, right);
        }
        return TextUtils.concat(left, "\n", right);
    }
}
