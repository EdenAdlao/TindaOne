package com.group5.tindaone.util;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Product photos are shrunk to a JPEG thumbnail and stored as a Base64 string
 * inside the product document. This avoids Firebase Storage (which needs the paid Blaze plan).
 */
public final class ImageUtils {

    public static final int THUMB_MAX_SIDE = 640;
    public static final int JPEG_QUALITY = 85;

    private ImageUtils() { }

    public static Bitmap decodeScaled(ContentResolver resolver, Uri uri, int maxSide) throws IOException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // ImageDecoder also applies the photo's rotation automatically
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri),
                    (decoder, info, source) -> {
                        int w = info.getSize().getWidth();
                        int h = info.getSize().getHeight();
                        float scale = Math.min(1f, (float) maxSide / Math.max(w, h));
                        decoder.setTargetSize(Math.max(1, Math.round(w * scale)),
                                Math.max(1, Math.round(h * scale)));
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    });
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = resolver.openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }
        int sample = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / sample > maxSide * 2) sample *= 2;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        try (InputStream in = resolver.openInputStream(uri)) {
            Bitmap bitmap = BitmapFactory.decodeStream(in, null, options);
            if (bitmap == null) throw new IOException("Cannot read image");
            return scaleDown(bitmap, maxSide);
        }
    }

    public static Bitmap scaleDown(Bitmap bitmap, int maxSide) {
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int longest = Math.max(w, h);
        if (longest <= maxSide) return bitmap;
        float scale = (float) maxSide / longest;
        return Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(w * scale)),
                Math.max(1, Math.round(h * scale)), true);
    }

    public static String toBase64(Bitmap bitmap) {
        Bitmap thumb = scaleDown(bitmap, THUMB_MAX_SIDE);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        thumb.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out);
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
    }

    public static Bitmap fromBase64(String base64) {
        if (base64 == null || base64.isEmpty()) return null;
        try {
            byte[] bytes = Base64.decode(base64, Base64.NO_WRAP);
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
