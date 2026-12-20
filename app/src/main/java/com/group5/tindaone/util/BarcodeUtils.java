package com.group5.tindaone.util;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Locale;

/** In-store barcode numbers (EAN-13 with the 200 prefix reserved for store use) and label images. */
public final class BarcodeUtils {

    public static final String STORE_PREFIX = "200";

    private BarcodeUtils() { }

    /** 200 + 9-digit running number + check digit = 13 digits. */
    public static String buildInStoreCode(long sequence) {
        String body = STORE_PREFIX + String.format(Locale.US, "%09d", sequence);
        return body + ean13CheckDigit(body);
    }

    public static int ean13CheckDigit(String body12) {
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            int digit = body12.charAt(i) - '0';
            sum += (i % 2 == 0) ? digit : digit * 3;
        }
        return (10 - (sum % 10)) % 10;
    }

    public static Bitmap encode(String code, int width, int height) throws Exception {
        if (code == null || code.trim().isEmpty()) return null;
        String trimmed = code.trim();
        BarcodeFormat format = (trimmed.length() == 13 && trimmed.matches("\\d{13}"))
                ? BarcodeFormat.EAN_13 : BarcodeFormat.CODE_128;
        BitMatrix matrix = new MultiFormatWriter().encode(trimmed, format, width, height);
        int w = matrix.getWidth();
        int h = matrix.getHeight();
        int[] pixels = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                pixels[y * w + x] = matrix.get(x, y) ? Color.BLACK : Color.WHITE;
            }
        }
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h);
        return bitmap;
    }

    /** A printable label: product name, barcode bars, and the number. */
    public static Bitmap buildLabel(String productName, String code) throws Exception {
        int width = 600;
        int height = 320;
        Bitmap label = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(label);
        canvas.drawColor(Color.WHITE);

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.BLACK);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(30f);
        paint.setFakeBoldText(true);
        String title = productName == null ? "" : productName.trim();
        if (title.length() > 32) title = title.substring(0, 31) + "...";
        canvas.drawText(title, width / 2f, 50f, paint);

        Bitmap bars = encode(code, 520, 160);
        if (bars != null) {
            canvas.drawBitmap(bars, (width - bars.getWidth()) / 2f, 70f, null);
        }

        paint.setFakeBoldText(false);
        paint.setTextSize(28f);
        paint.setTypeface(Typeface.MONOSPACE);
        canvas.drawText(code, width / 2f, 280f, paint);
        return label;
    }

    /** Saves to Pictures/TindaOne. Works on Android 10 and newer; returns false otherwise. */
    public static boolean savePng(Context context, Bitmap bitmap, String name) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false;
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, name + ".png");
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/TindaOne");
        Uri uri = context.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) return false;
        try (OutputStream out = context.getContentResolver().openOutputStream(uri)) {
            return out != null && bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (IOException e) {
            return false;
        }
    }
}
