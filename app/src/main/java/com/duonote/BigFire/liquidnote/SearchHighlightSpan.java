package com.duonote.BigFire.liquidnote;

import android.text.style.BackgroundColorSpan;

/**
 * 编辑页内查找高亮：只用于界面显示。
 * RichText.toStored 会把它从序列化副本里剔除，避免把底色写进笔记内容。
 */
public class SearchHighlightSpan extends BackgroundColorSpan {
    public SearchHighlightSpan(int color) {
        super(color);
    }
}