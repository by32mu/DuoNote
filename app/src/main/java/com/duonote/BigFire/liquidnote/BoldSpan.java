package com.duonote.BigFire.liquidnote;

import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.style.StyleSpan;

/**
 * 加黑加粗：在系统 bold 字重之外再叠加伪粗体，选中文字更黑更粗。
 */
public class BoldSpan extends StyleSpan {

    public BoldSpan() {
        super(Typeface.BOLD);
    }

    public BoldSpan(int style) {
        super(style);
    }

    @Override
    public void updateDrawState(TextPaint ds) {
        super.updateDrawState(ds);
        ds.setFakeBoldText(true);
    }

    @Override
    public void updateMeasureState(TextPaint ds) {
        super.updateMeasureState(ds);
        ds.setFakeBoldText(true);
    }
}
