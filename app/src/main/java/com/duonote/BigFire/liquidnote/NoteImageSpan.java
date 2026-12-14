package com.duonote.BigFire.liquidnote;

import android.graphics.drawable.Drawable;
import android.text.style.ImageSpan;

/** 正文内嵌图片的 Span：记住图片文件名，保存时换回 [[lnimg:文件名]] token。 */
public class NoteImageSpan extends ImageSpan {

    private final String name;

    public NoteImageSpan(Drawable drawable, String name) {
        super(drawable, name, ImageSpan.ALIGN_BOTTOM);
        this.name = name;
    }

    public String name() {
        return name;
    }
}
