package com.duonote.BigFire;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public final class Ui {

    private Ui() {
    }

    public static int dp(Context c, float value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    /** 列表里的相对时间：今天 HH:mm / 昨天 / M月d日 */
    public static String noteTime(long millis) {
        Calendar now = Calendar.getInstance();
        Calendar target = Calendar.getInstance();
        target.setTimeInMillis(millis);
        SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.getDefault());
        if (sameDay(now, target)) {
            return "今天 " + hm.format(new Date(millis));
        }
        Calendar yesterday = (Calendar) now.clone();
        yesterday.add(Calendar.DAY_OF_YEAR, -1);
        if (sameDay(yesterday, target)) {
            return "昨天 " + hm.format(new Date(millis));
        }
        if (now.get(Calendar.YEAR) == target.get(Calendar.YEAR)) {
            return new SimpleDateFormat("M月d日", Locale.getDefault()).format(new Date(millis));
        }
        return new SimpleDateFormat("yyyy年M月d日", Locale.getDefault()).format(new Date(millis));
    }

    public static String clock(long millis) {
        return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(millis));
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    public static String countText(String body, String draft) {
        int n = RichText.toPlain(body).length() + RichText.toPlain(draft).length();
        return n + " 字";
    }
}
