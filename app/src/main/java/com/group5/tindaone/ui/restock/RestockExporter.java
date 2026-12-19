package com.group5.tindaone.ui.restock;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import androidx.core.content.FileProvider;

import com.group5.tindaone.model.RestockItem;
import com.group5.tindaone.model.RestockList;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

/** Turns a restock list into copyable text or a PDF (A4, multi-page, with a tick-box column). */
public final class RestockExporter {

    private static final int PAGE_W = 595;
    private static final int PAGE_H = 842;
    private static final int MARGIN = 40;
    private static final float X_NAME = MARGIN + 22;
    private static final float X_CAT = 320;
    private static final float X_BUY = 440;
    private static final float X_BOUGHT = 490;

    private RestockExporter() { }

    public static String fileName(RestockList list) {
        return "TindaOne-Restock-" + list.getDateKey() + "-List" + list.getSeq() + ".pdf";
    }

    // -------------------------------------------------------------------- text

    public static String buildText(RestockList list, List<RestockItem> items) {
        StringBuilder sb = new StringBuilder();
        sb.append("TindaOne Restock List\n");
        sb.append(list.displayName()).append('\n');
        sb.append(list.isDone() ? "Status: Finished" : "Status: Open").append("\n\n");
        int n = 1;
        int units = 0;
        for (RestockItem it : items) {
            sb.append(n++).append(". ").append(it.getName())
                    .append(" \u2013 buy ").append(it.getQtyToBuy());
            if (it.getBought()) sb.append("  \u2713 bought ").append(it.getBoughtQty());
            sb.append('\n');
            units += it.getQtyToBuy();
        }
        sb.append("\nTotal: ").append(items.size()).append(" items, ").append(units).append(" units");
        return sb.toString();
    }

    // --------------------------------------------------------------------- pdf

    public static PdfDocument buildPdf(RestockList list, List<RestockItem> items) {
        PdfDocument pdf = new PdfDocument();
        Paint title = text(20f, true);
        Paint sub = text(12f, false);
        Paint head = text(11f, true);
        Paint body = text(11f, false);
        Paint rule = new Paint();
        rule.setColor(Color.GRAY);
        rule.setStrokeWidth(0.8f);
        Paint box = new Paint(Paint.ANTI_ALIAS_FLAG);
        box.setStyle(Paint.Style.STROKE);
        box.setStrokeWidth(1f);
        box.setColor(Color.BLACK);

        int pageNo = 1;
        PdfDocument.Page page = pdf.startPage(new PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create());
        Canvas c = page.getCanvas();
        float y = MARGIN + 18;

        c.drawText("TindaOne - Restock List", MARGIN, y, title);
        y += 24;
        c.drawText(list.displayName(), MARGIN, y, sub);
        y += 16;
        String by = list.getCreatedByName() == null || list.getCreatedByName().isEmpty()
                ? "" : " \u00B7 prepared by " + list.getCreatedByName();
        c.drawText((list.isDone() ? "Finished" : "Open") + by, MARGIN, y, sub);
        y += 24;
        y = drawHeader(c, y, head, rule);

        int units = 0;
        for (RestockItem it : items) {
            if (y > PAGE_H - MARGIN - 40) {
                pdf.finishPage(page);
                pageNo++;
                page = pdf.startPage(new PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create());
                c = page.getCanvas();
                y = MARGIN + 18;
                y = drawHeader(c, y, head, rule);
            }
            c.drawRect(MARGIN, y - 9, MARGIN + 11, y + 2, box);
            if (it.getBought()) {   // hand-drawn check mark (no font dependency)
                c.drawLine(MARGIN + 2, y - 3, MARGIN + 5, y, box);
                c.drawLine(MARGIN + 5, y, MARGIN + 10, y - 8, box);
            }
            c.drawText(fit(body, it.getName(), X_CAT - X_NAME - 8), X_NAME, y, body);
            c.drawText(fit(body, it.getCategory(), X_BUY - X_CAT - 8), X_CAT, y, body);
            c.drawText(String.valueOf(it.getQtyToBuy()), X_BUY, y, body);
            c.drawText(it.getBought() ? String.valueOf(it.getBoughtQty()) : (list.isDone() ? "-" : ""),
                    X_BOUGHT, y, body);
            units += it.getQtyToBuy();
            y += 20;
        }

        y += 6;
        c.drawLine(MARGIN, y, PAGE_W - MARGIN, y, rule);
        y += 18;
        c.drawText("Total: " + items.size() + " items \u00B7 " + units + " units to buy", MARGIN, y, head);
        pdf.finishPage(page);
        return pdf;
    }

    private static float drawHeader(Canvas c, float y, Paint head, Paint rule) {
        c.drawText("Item", X_NAME, y, head);
        c.drawText("Category", X_CAT, y, head);
        c.drawText("Buy", X_BUY, y, head);
        c.drawText("Bought", X_BOUGHT, y, head);
        y += 6;
        c.drawLine(MARGIN, y, PAGE_W - MARGIN, y, rule);
        return y + 18;
    }

    private static Paint text(float size, boolean bold) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.BLACK);
        p.setTextSize(size);
        p.setFakeBoldText(bold);
        return p;
    }

    private static String fit(Paint p, String s, float maxWidth) {
        if (s == null) return "";
        if (p.measureText(s) <= maxWidth) return s;
        int end = s.length();
        while (end > 0 && p.measureText(s.substring(0, end) + "\u2026") > maxWidth) end--;
        return s.substring(0, end) + "\u2026";
    }

    // ------------------------------------------------------------------ saving

    /** Android 10+: saves to Downloads/TindaOne (no storage permission needed). */
    public static Uri savePdfToDownloads(Context context, PdfDocument pdf, String fileName) throws IOException {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) throw new IOException("Needs Android 10+");
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
        values.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
        values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/TindaOne");
        Uri uri = context.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("Could not create the file");
        try (OutputStream out = context.getContentResolver().openOutputStream(uri)) {
            if (out == null) throw new IOException("Could not open the file");
            pdf.writeTo(out);
        }
        return uri;
    }

    /** Android 7-9: writes to the app cache and returns a shareable content:// Uri. */
    public static Uri writeToCacheForShare(Context context, PdfDocument pdf, String fileName) throws IOException {
        File dir = new File(context.getCacheDir(), "pdf");
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("Could not create folder");
        File file = new File(dir, fileName);
        try (FileOutputStream out = new FileOutputStream(file)) {
            pdf.writeTo(out);
        }
        return FileProvider.getUriForFile(context, context.getPackageName() + ".fileprovider", file);
    }
}
