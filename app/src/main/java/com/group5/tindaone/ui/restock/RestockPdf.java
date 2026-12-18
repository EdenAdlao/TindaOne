package com.group5.tindaone.ui.restock;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.text.TextPaint;
import android.text.TextUtils;

import com.group5.tindaone.model.RestockItem;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

/** Draws a simple printable checklist: empty box, product name, quantity to buy. */
public final class RestockPdf {

    private static final int PAGE_W = 595;   // A4 at 72 dpi
    private static final int PAGE_H = 842;
    private static final int MARGIN = 48;
    private static final int ROW_H = 38;

    private RestockPdf() { }

    public static void write(Context context, Uri uri, List<RestockItem> items, String dateLabel)
            throws IOException {
        PdfDocument doc = new PdfDocument();
        try {
            TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            title.setTextSize(20);
            title.setFakeBoldText(true);
            TextPaint body = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            body.setTextSize(13);
            TextPaint muted = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            muted.setTextSize(11);
            muted.setColor(0xFF666666);
            Paint box = new Paint(Paint.ANTI_ALIAS_FLAG);
            box.setStyle(Paint.Style.STROKE);
            box.setStrokeWidth(1.5f);

            int pageNo = 1;
            PdfDocument.Page page = newPage(doc, pageNo);
            Canvas canvas = page.getCanvas();
            float y = MARGIN + 20;

            canvas.drawText("TindaOne restock list", MARGIN, y, title);
            y += 20;
            canvas.drawText(dateLabel + "  |  " + items.size()
                    + (items.size() == 1 ? " item" : " items") + " to buy", MARGIN, y, muted);
            y += 32;

            float nameWidth = PAGE_W - 2 * MARGIN - 26 - 80;
            for (RestockItem r : items) {
                if (y + ROW_H > PAGE_H - MARGIN) {
                    doc.finishPage(page);
                    pageNo++;
                    page = newPage(doc, pageNo);
                    canvas = page.getCanvas();
                    y = MARGIN + 20;
                }
                canvas.drawRect(MARGIN, y - 12, MARGIN + 14, y + 2, box);
                String name = TextUtils.ellipsize(r.getProductName(), body, nameWidth,
                        TextUtils.TruncateAt.END).toString();
                canvas.drawText(name, MARGIN + 26, y, body);
                String qty = "Buy " + r.getSuggestedQty();
                canvas.drawText(qty, PAGE_W - MARGIN - body.measureText(qty), y, body);
                canvas.drawText("In stock: " + r.getCurrentStock()
                        + "  |  alert at " + r.getLowStockThreshold(), MARGIN + 26, y + 15, muted);
                y += ROW_H;
            }
            doc.finishPage(page);

            try (OutputStream out = context.getContentResolver().openOutputStream(uri)) {
                if (out == null) throw new IOException("Cannot open the file");
                doc.writeTo(out);
            }
        } finally {
            doc.close();
        }
    }

    private static PdfDocument.Page newPage(PdfDocument doc, int number) {
        return doc.startPage(new PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, number).create());
    }
}