package com.example.manager_room.util;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.ExifInterface;
import android.net.Uri;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Nén ảnh phòng để lưu thẳng trong Firestore (collection roomImages, mỗi phòng 1 tài liệu).
 *
 * Giới hạn kích thước:
 *  - Một tài liệu Firestore tối đa 1 MiB (1.048.576 byte).
 *  - Ảnh sau khi nén (JPEG) tối đa MAX_JPEG_BYTES = 150 KB (153.600 byte).
 *  - Base64 lớn hơn dữ liệu gốc khoảng 4/3 lần, nên chuỗi tối đa MAX_BASE64_CHARS = 204.800 ký tự,
 *    chỉ khoảng 20% giới hạn 1 MiB (còn dư rất nhiều cho các trường khác).
 *  - Security Rules chặn thêm ở máy chủ: trường data không quá 250.000 ký tự.
 */
public final class RoomImageUtils {
    /** Dung lượng JPEG tối đa sau khi nén: 150 KB. */
    public static final int MAX_JPEG_BYTES = 150 * 1024;
    /** Độ dài chuỗi Base64 tối đa tương ứng với MAX_JPEG_BYTES (204.800 ký tự). */
    public static final int MAX_BASE64_CHARS = ((MAX_JPEG_BYTES + 2) / 3) * 4;
    /** Cạnh dài nhất của ảnh sau khi thu nhỏ (pixel). */
    public static final int MAX_EDGE_PX = 1024;

    private static final int[] QUALITIES = {85, 75, 65, 55, 45, 35};
    private static final float[] SCALES = {1f, 0.8f, 0.64f, 0.5f, 0.4f};

    private RoomImageUtils() { }

    /** Ảnh không nén được xuống dưới MAX_JPEG_BYTES. */
    public static class TooBigException extends Exception {
        public TooBigException() {
            super("Image cannot be compressed under " + MAX_JPEG_BYTES + " bytes");
        }
    }

    /**
     * Đọc ảnh từ uri, thu nhỏ và nén thành JPEG không quá MAX_JPEG_BYTES.
     * Chạy ở luồng nền (đọc và xử lý ảnh khá nặng).
     */
    public static byte[] compress(ContentResolver cr, Uri uri) throws IOException, TooBigException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = cr.openInputStream(uri)) {
            if (in == null) throw new IOException("Cannot open image");
            BitmapFactory.decodeStream(in, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IOException("Not an image");

        int longest = Math.max(bounds.outWidth, bounds.outHeight);
        int sample = 1;
        while (longest / (sample * 2) >= MAX_EDGE_PX) sample *= 2;

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap src;
        try (InputStream in = cr.openInputStream(uri)) {
            if (in == null) throw new IOException("Cannot open image");
            src = BitmapFactory.decodeStream(in, null, opts);
        }
        if (src == null) throw new IOException("Cannot decode image");

        int rotation = readRotation(cr, uri);
        boolean swap = rotation == 90 || rotation == 270;
        int w = swap ? src.getHeight() : src.getWidth();
        int h = swap ? src.getWidth() : src.getHeight();
        float baseScale = Math.min(1f, (float) MAX_EDGE_PX / Math.max(w, h));

        try {
            for (float extra : SCALES) {
                Bitmap out = render(src, rotation, baseScale * extra);
                try {
                    for (int q : QUALITIES) {
                        ByteArrayOutputStream bos = new ByteArrayOutputStream();
                        out.compress(Bitmap.CompressFormat.JPEG, q, bos);
                        if (bos.size() <= MAX_JPEG_BYTES) return bos.toByteArray();
                    }
                } finally {
                    out.recycle();
                }
            }
        } finally {
            src.recycle();
        }
        throw new TooBigException();
    }

    public static String toBase64(byte[] jpeg) {
        return Base64.encodeToString(jpeg, Base64.NO_WRAP);
    }

    /** Giải mã ảnh từ chuỗi Base64; trả về null nếu dữ liệu hỏng. */
    public static Bitmap fromBase64(String data) {
        if (data == null || data.isEmpty()) return null;
        try {
            byte[] bytes = Base64.decode(data, Base64.NO_WRAP);
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // Xoay, thu nhỏ và đặt lên nền trắng (JPEG không có kênh trong suốt)
    private static Bitmap render(Bitmap src, int rotation, float scale) {
        Matrix m = new Matrix();
        m.postRotate(rotation);
        m.postScale(scale, scale);
        RectF r = new RectF(0, 0, src.getWidth(), src.getHeight());
        m.mapRect(r);
        m.postTranslate(-r.left, -r.top);
        Bitmap out = Bitmap.createBitmap(Math.max(1, Math.round(r.width())),
                Math.max(1, Math.round(r.height())), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(Color.WHITE);
        c.drawBitmap(src, m, new Paint(Paint.FILTER_BITMAP_FLAG));
        return out;
    }

    private static int readRotation(ContentResolver cr, Uri uri) {
        try (InputStream in = cr.openInputStream(uri)) {
            if (in == null) return 0;
            int o = new ExifInterface(in).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            switch (o) {
                case ExifInterface.ORIENTATION_ROTATE_90: return 90;
                case ExifInterface.ORIENTATION_ROTATE_180: return 180;
                case ExifInterface.ORIENTATION_ROTATE_270: return 270;
                default: return 0;
            }
        } catch (Exception e) {
            return 0;
        }
    }
}
