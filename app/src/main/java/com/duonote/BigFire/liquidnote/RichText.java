package com.duonote.BigFire.liquidnote;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.Html;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ImageSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.regex.Matcher;

/**
 * 富文本持久化：
 * - 有格式（加粗/斜体/下划线/删除线/字号）或内嵌图片时存成 HTML；
 * - 纯文本保持原样，旧笔记与 WebDAV .txt 完全兼容；
 * - 内嵌图片在存储形态里是 [[lnimg:文件名]]，加载时还原成 NoteImageSpan；
 * - 加载时 HTML 还原为 Spanned，纯文本原样返回（不做实体解码，避免改动用户原文）。
 */
public final class RichText {

    private RichText() {
    }

    /** 是否含有需要持久化的格式 span（含内嵌图片）。 */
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
                || sp.getSpans(0, len, AbsoluteSizeSpan.class).length > 0
                || sp.getSpans(0, len, ImageSpan.class).length > 0;
    }

    /** 存储形态：有格式或有图片时转 HTML，否则原样纯文本。 */
    public static String toStored(CharSequence cs) {
        if (cs == null) {
            return "";
        }
        if (cs instanceof Spanned) {
            // 编辑页内查找的高亮只用于显示，不能写进笔记内容
            Spanned src = (Spanned) cs;
            SearchHighlightSpan[] marks = src.getSpans(0, src.length(), SearchHighlightSpan.class);
            if (marks.length > 0) {
                SpannableStringBuilder clean = new SpannableStringBuilder(src);
                for (SearchHighlightSpan mark : marks) {
                    clean.removeSpan(mark);
                }
                cs = clean;
            }
        }
        if (cs instanceof Spanned && hasFormatting(cs)) {
            try {
                Spanned sp = (Spanned) cs;
                if (sp.getSpans(0, sp.length(), ImageSpan.class).length > 0) {
                    sp = imagesAsTokens(sp);
                }
                return Html.toHtml(sp, Html.TO_HTML_PARAGRAPH_LINES_CONSECUTIVE);
            } catch (Throwable ignored) {
                return cs.toString();
            }
        }
        return cs.toString();
    }

    /** 把图片占位符换成 [[lnimg:文件名]] 文本，再来交给 Html.toHtml。 */
    private static Spanned imagesAsTokens(Spanned src) {
        SpannableStringBuilder sb = new SpannableStringBuilder(src);
        ImageSpan[] spans = sb.getSpans(0, sb.length(), ImageSpan.class);
        Arrays.sort(spans, (a, b) -> sb.getSpanStart(b) - sb.getSpanStart(a));
        for (ImageSpan span : spans) {
            int s = sb.getSpanStart(span);
            int e = sb.getSpanEnd(span);
            if (s < 0 || e < s) {
                continue;
            }
            String name = span instanceof NoteImageSpan
                    ? ((NoteImageSpan) span).name() : span.getSource();
            if (name == null || name.isEmpty()) {
                continue;
            }
            sb.removeSpan(span);
            sb.replace(s, e, NoteImages.token(name));
        }
        return sb;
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

    /** 从存储形态还原成可显示的 Spanned（不加载图片，仅保留 token 文本）。纯文本原样返回。 */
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

    /** 从存储形态还原，并把 [[lnimg:...]] 换回内嵌图片；maxWidthPx 为图片显示宽度。 */
    public static Spanned fromStored(Context context, String s, int maxWidthPx) {
        Spanned base = fromStored(s);
        if (context == null || maxWidthPx <= 0) {
            return base;
        }
        return restoreImages(context, base, maxWidthPx);
    }

    /** 把文本里的图片 token 替换成占位符 + NoteImageSpan；文件缺失的 token 保持原样。 */
    private static Spanned restoreImages(Context context, Spanned src, int maxWidthPx) {
        String plain = src.toString();
        if (!plain.contains(NoteImages.PREFIX)) {
            return src;
        }
        Matcher m = NoteImages.TOKEN.matcher(plain);
        ArrayList<int[]> ranges = new ArrayList<>();
        ArrayList<String> names = new ArrayList<>();
        while (m.find()) {
            ranges.add(new int[]{m.start(), m.end()});
            names.add(m.group(1));
        }
        if (ranges.isEmpty()) {
            return src;
        }
        SpannableStringBuilder sb = new SpannableStringBuilder(src);
        for (int i = ranges.size() - 1; i >= 0; i--) {
            String name = names.get(i);
            Drawable d = NoteImages.loadDrawable(context, name, maxWidthPx);
            if (d == null) {
                continue;
            }
            int s = ranges.get(i)[0];
            int e = ranges.get(i)[1];
            sb.replace(s, e, "\uFFFC");
            sb.setSpan(new NoteImageSpan(d, name), s, s + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sb;
    }

    /** 是否有实际内容：文字（去图片 token 后）非空，或至少引用了一张图片。 */
    public static boolean hasContent(String stored) {
        if (stored == null || stored.isEmpty()) {
            return false;
        }
        if (!toPlain(stored).trim().isEmpty()) {
            return true;
        }
        return !NoteImages.namesIn(stored).isEmpty();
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

    /** 存储形态对应的纯文本（用于分享 / 预览 / 搜索 / 标题），内嵌图片 token 会被去掉。 */
    public static String toPlain(String stored) {
        if (stored == null || stored.isEmpty()) {
            return "";
        }
        String text;
        if (!isHtml(stored)) {
            text = stored;
        } else {
            CharSequence cs = fromStored(stored);
            text = cs == null ? "" : cs.toString();
        }
        if (text.contains(NoteImages.PREFIX)) {
            text = NoteImages.TOKEN.matcher(text).replaceAll("");
            text = text.replaceAll("\\n{3,}", "\n\n");
        }
        return text;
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
