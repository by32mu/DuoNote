package com.duonote.BigFire.liquidnote;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.media.ExifInterface;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 笔记 / 创作正文里的内嵌图片。
 * 图片文件存 files/liquidnote/images/，正文（txt / HTML）里用 [[lnimg:文件名]] 占位，
 * 打开笔记时再把 token 还原成 NoteImageSpan 显示在文本框里。
 */
public final class NoteImages {

    public static final String PREFIX = "[[lnimg:";
    public static final String SUFFIX = "]]";
    public static final Pattern TOKEN = Pattern.compile("\\[\\[lnimg:([A-Za-z0-9_.-]+)\\]\\]");
    /** 保存时把长边压到 1280px 以内，兼顾清晰度与文件大小。 */
    private static final int MAX_SIDE = 1280;

    private NoteImages() {
    }

    public static File dir(Context context) {
        File d = new File(context.getApplicationContext().getFilesDir(), "liquidnote/images");
        if (!d.exists()) {
            //noinspection ResultOfMethodCallIgnored
            d.mkdirs();
        }
        return d;
    }

    public static String token(String name) {
        return PREFIX + name + SUFFIX;
    }

    /** 只接受安全文件名，避免 token 被拼成目录穿越路径。 */
    public static File file(Context context, String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '.' || c == '_' || c == '-';
            if (!ok) {
                return null;
            }
        }
        if (name.startsWith(".")) {
            return null;
        }
        return new File(dir(context), name);
    }

    /** 文本里引用到的图片文件名（去重，保持出现顺序）。 */
    public static List<String> namesIn(String stored) {
        ArrayList<String> out = new ArrayList<>();
        if (stored == null || !stored.contains(PREFIX)) {
            return out;
        }
        Matcher m = TOKEN.matcher(stored);
        while (m.find()) {
            String n = m.group(1);
            if (!out.contains(n)) {
                out.add(n);
            }
        }
        return out;
    }

    /** 按给定显示宽度解码出图片 Drawable；文件不存在或损坏时返回 null。 */
    public static Drawable loadDrawable(Context context, String name, int maxWidthPx) {
        File f = file(context, name);
        if (f == null || !f.exists()) {
            return null;
        }
        try {
            int target = Math.max(1, maxWidthPx);
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), bounds);
            int w = bounds.outWidth;
            int h = bounds.outHeight;
            if (w <= 0 || h <= 0) {
                return null;
            }
            int sample = 1;
            while (w / (sample * 2) >= target) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
            if (bmp == null) {
                return null;
            }
            if (bmp.getWidth() > target) {
                int th = Math.max(1, Math.round(bmp.getHeight() * (target / (float) bmp.getWidth())));
                Bitmap scaled = Bitmap.createScaledBitmap(bmp, target, th, true);
                if (scaled != bmp) {
                    bmp.recycle();
                }
                bmp = scaled;
            }
            BitmapDrawable d = new BitmapDrawable(context.getResources(), bmp);
            d.setBounds(0, 0, bmp.getWidth(), bmp.getHeight());
            return d;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 从相册 / 文件 Uri 解码照片：按 EXIF 摆正、等比缩到长边 maxSide 内（不主动放大）。 */
    public static Bitmap decodeUri(Context context, Uri uri, int maxSide) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        InputStream in = context.getContentResolver().openInputStream(uri);
        if (in == null) {
            throw new IOException("无法读取图片");
        }
        try {
            BitmapFactory.decodeStream(in, null, bounds);
        } finally {
            in.close();
        }
        int w = bounds.outWidth;
        int h = bounds.outHeight;
        if (w <= 0 || h <= 0) {
            throw new IOException("不是有效的图片");
        }
        int limit = Math.max(1, maxSide);
        int sample = 1;
        while (Math.max(w, h) / (sample * 2) >= limit) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        in = context.getContentResolver().openInputStream(uri);
        if (in == null) {
            throw new IOException("无法读取图片");
        }
        Bitmap bmp;
        try {
            bmp = BitmapFactory.decodeStream(in, null, opts);
        } finally {
            in.close();
        }
        if (bmp == null) {
            throw new IOException("图片解码失败");
        }

        int orientation = ExifInterface.ORIENTATION_NORMAL;
        InputStream exifIn = null;
        try {
            exifIn = context.getContentResolver().openInputStream(uri);
            if (exifIn != null) {
                orientation = new ExifInterface(exifIn)
                        .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            }
        } catch (Throwable ignored) {
        } finally {
            if (exifIn != null) {
                try {
                    exifIn.close();
                } catch (Exception ignored) {
                }
            }
        }
        bmp = applyOrientation(bmp, orientation);

        int bw = bmp.getWidth();
        int bh = bmp.getHeight();
        int max = Math.max(bw, bh);
        if (max > limit) {
            float r = limit / (float) max;
            Bitmap scaled = Bitmap.createScaledBitmap(bmp,
                    Math.max(1, Math.round(bw * r)), Math.max(1, Math.round(bh * r)), true);
            if (scaled != bmp) {
                bmp.recycle();
            }
            bmp = scaled;
        }
        return bmp;
    }

    /** 从相册 Uri 读取照片：按 EXIF 摆正、等比缩到长边 1280px 内，存成 JPEG，返回文件名。 */
    public static String saveFromUri(Context context, Uri uri) throws Exception {
        Bitmap bmp = decodeUri(context, uri, MAX_SIDE);
        String name = "img_" + UUID.randomUUID().toString().replace("-", "") + ".jpg";
        File target = new File(dir(context), name);
        try (FileOutputStream out = new FileOutputStream(target)) {
            if (!bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)) {
                throw new IOException("图片保存失败");
            }
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            target.delete();
            throw e;
        } finally {
            bmp.recycle();
        }
        return name;
    }

    /** 涂鸦保存：用同尺寸的新位图覆盖原图片文件（文件名不变，正文 token 无需改动）。 */
    public static void overwrite(Context context, String name, Bitmap bitmap) throws Exception {
        File target = file(context, name);
        if (target == null || !target.exists()) {
            throw new IOException("图片不存在");
        }
        File tmp = new File(target.getParentFile(), name + ".tmp");
        try {
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)) {
                    throw new IOException("保存失败");
                }
            }
            if (!tmp.renameTo(target)) {
                // 个别文件系统 rename 不能覆盖已有文件，退回先删后改名
                if (target.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    target.delete();
                }
                if (!tmp.renameTo(target)) {
                    throw new IOException("保存失败");
                }
            }
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw e;
        }
    }

    private static Bitmap applyOrientation(Bitmap src, int orientation) {
        Matrix m = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                m.setScale(-1, 1);
                break;
            case ExifInterface.ORIENTATION_ROTATE_180:
                m.setRotate(180);
                break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                m.setScale(1, -1);
                break;
            case ExifInterface.ORIENTATION_TRANSPOSE:
                m.setRotate(90);
                m.postScale(-1, 1);
                break;
            case ExifInterface.ORIENTATION_ROTATE_90:
                m.setRotate(90);
                break;
            case ExifInterface.ORIENTATION_TRANSVERSE:
                m.setRotate(-90);
                m.postScale(-1, 1);
                break;
            case ExifInterface.ORIENTATION_ROTATE_270:
                m.setRotate(-90);
                break;
            default:
                return src;
        }
        try {
            Bitmap out = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
            if (out != src) {
                src.recycle();
            }
            return out;
        } catch (Throwable t) {
            return src;
        }
    }
}
