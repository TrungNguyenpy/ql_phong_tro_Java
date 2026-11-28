package com.example.manager_room.util;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.os.Handler;
import android.os.Looper;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.data.entity.MeterReading;
import com.google.firebase.firestore.FirebaseFirestore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Tạo file PDF trong cache/pdf/ (Phần 4A). Việc mở, chia sẻ, lưu do {@link PdfActions} đảm nhiệm.
 * Hóa đơn: tự ngắt trang, bảng khoản mục có chỉ số điện nước và đơn giá (nếu đọc được), tiêu đề chủ trọ.
 */
public class PdfExporter {
    private static final int PAGE_W = 595, PAGE_H = 842, MARGIN = 40;
    private static final int COLOR_PRIMARY = 0xFF3B5B8C;
    private static final int COLOR_HEADER_BG = 0xFFE8EDF5;
    private static final int COLOR_LINE = 0xFFD0D5DD;
    private static final int COLOR_MUTED = 0xFF667085;
    private static final int COLOR_GREEN = 0xFF2E7D32;
    private static final int COLOR_RED = 0xFFC62828;
    private static final int COLOR_WARNING = 0xFFE65100;

    public interface Callback {
        void onReady(File file);

        void onError(String message);
    }

    private interface ReadingCallback {
        void done(MeterReading reading);
    }

    // ---------- Hợp đồng ----------

    // Chạy trên luồng gọi; ném IOException nếu không ghi được file
    public static File exportContractToPdf(Context context, CharSequence content, String fileName) throws IOException {
        final int textW = PAGE_W - 2 * 50;
        final int usableH = PAGE_H - 2 * 50;

        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.BLACK);
        paint.setTextSize(11f);
        paint.setTypeface(Typeface.SERIF);

        StaticLayout layout = StaticLayout.Builder
                .obtain(content, 0, content.length(), paint, textW)
                .setLineSpacing(0f, 1.2f)
                .build();

        PdfDocument document = new PdfDocument();
        try {
            int top = 0, pageNumber = 1;
            while (top < layout.getHeight()) {
                int limit = top + usableH;
                int line = layout.getLineForVertical(limit);
                int bottom = layout.getLineBottom(line) <= limit ? layout.getLineBottom(line) : layout.getLineTop(line);
                if (bottom <= top) bottom = limit;

                PdfDocument.Page page = document.startPage(
                        new PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNumber++).create());
                Canvas canvas = page.getCanvas();
                canvas.save();
                canvas.translate(50, 50 - top);
                canvas.clipRect(0, top, textW, bottom);
                layout.draw(canvas);
                canvas.restore();
                document.finishPage(page);
                top = bottom;
            }
            return write(context, document, fileName);
        } finally {
            document.close();
        }
    }

    // ---------- Hóa đơn ----------

    // Đọc thông tin chủ trọ và chỉ số điện nước (nếu có) rồi dựng PDF ở luồng nền; callback chạy ở luồng chính
    public static void exportInvoiceToPdf(Context context, Invoice invoice, String roomName,
                                          String tenantName, Callback callback) {
        final Context app = context.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        final LandlordInfo landlord = new LandlordInfo();
        landlord.load(() -> loadReading(invoice, reading -> new Thread(() -> {
            try {
                File f = buildInvoice(app, invoice, roomName, tenantName, landlord, reading);
                main.post(() -> callback.onReady(f));
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                main.post(() -> callback.onError(msg));
            }
        }).start()));
    }

    private static void loadReading(Invoice invoice, ReadingCallback cb) {
        String id = invoice.getMeterReadingId();
        if (id == null || id.isEmpty()) {
            cb.done(null);
            return;
        }
        FirebaseFirestore.getInstance().collection("meterReadings").document(id).get()
                .addOnSuccessListener(d -> cb.done(d.exists() ? d.toObject(MeterReading.class) : null))
                .addOnFailureListener(e -> cb.done(null)); // không đọc được thì in hóa đơn chỉ có tiền
    }

    private static File buildInvoice(Context ctx, Invoice inv, String roomName, String tenantName,
                                     LandlordInfo landlord, MeterReading reading) throws IOException {
        final Locale vi = new Locale("vi", "VN");
        final NumberFormat money = NumberFormat.getCurrencyInstance(vi);
        final PageWriter w = new PageWriter(ctx);
        final int contentW = PAGE_W - 2 * MARGIN;

        TextPaint body = paint(11f, false, Color.BLACK);
        TextPaint bold = paint(11f, true, Color.BLACK);
        TextPaint muted = paint(10f, false, COLOR_MUTED);

        w.newPage();

        // Dải tiêu đề
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(COLOR_PRIMARY);
        w.canvas.drawRoundRect(new RectF(MARGIN, w.y, MARGIN + contentW, w.y + 58), 10, 10, fill);
        TextPaint title = paint(18f, true, Color.WHITE);
        TextPaint sub = paint(11f, false, Color.WHITE);
        w.canvas.drawText(ctx.getString(R.string.pdf_title), MARGIN + 16, w.y + 26, title);
        w.canvas.drawText(ctx.getString(R.string.pdf_period, inv.getMonth(), inv.getYear()),
                MARGIN + 16, w.y + 46, sub);
        w.y += 58 + 16;

        // Thông tin chủ trọ
        String property = landlord.get(LandlordInfo.PROPERTY);
        String address = landlord.get(LandlordInfo.ADDRESS);
        String owner = landlord.get(LandlordInfo.NAME);
        String phone = landlord.get(LandlordInfo.PHONE);
        if (!property.isEmpty()) w.block(property, MARGIN, contentW, bold, Layout.Alignment.ALIGN_NORMAL);
        if (!address.isEmpty()) w.block(address, MARGIN, contentW, body, Layout.Alignment.ALIGN_NORMAL);
        if (!owner.isEmpty()) {
            String line = phone.isEmpty() ? ctx.getString(R.string.pdf_landlord_name, owner)
                    : ctx.getString(R.string.pdf_landlord_contact, owner, phone);
            w.block(line, MARGIN, contentW, muted, Layout.Alignment.ALIGN_NORMAL);
        }
        if (!property.isEmpty() || !address.isEmpty() || !owner.isEmpty()) w.y += 10;

        // Thông tin hóa đơn
        w.infoRow(ctx.getString(R.string.pdf_label_room), roomName, body, bold);
        w.infoRow(ctx.getString(R.string.pdf_label_tenant), tenantName, body, bold);
        w.infoRow(ctx.getString(R.string.pdf_label_date), formatDate(inv.getCreatedDate()), body, bold);
        // Trạng thái 4 mức (quá hạn tính theo pay_day trong thông tin chủ trọ) + số đã thu / còn nợ
        final String payDayRaw = landlord.get(LandlordInfo.PAY_DAY);
        final InvoiceCalculator.Status st = InvoiceCalculator.status(inv, payDayRaw, InvoiceCalculator.today());
        final long collected = InvoiceCalculator.collected(inv);
        final long remaining = InvoiceCalculator.remaining(inv);
        int statusRes, statusColor;
        switch (st) {
            case PAID:
                statusRes = R.string.pdf_paid;
                statusColor = COLOR_GREEN;
                break;
            case PARTIAL:
                statusRes = R.string.pdf_partial;
                statusColor = COLOR_PRIMARY;
                break;
            case OVERDUE:
                statusRes = R.string.pdf_overdue;
                statusColor = COLOR_WARNING;
                break;
            default:
                statusRes = R.string.pdf_unpaid;
                statusColor = COLOR_RED;
        }
        TextPaint statusPaint = paint(11f, true, statusColor);
        w.infoRow(ctx.getString(R.string.pdf_label_status), ctx.getString(statusRes), body, statusPaint);
        if (collected > 0) {
            w.infoRow(ctx.getString(R.string.pdf_label_collected), money.format(collected), body, bold);
            if (remaining > 0) {
                w.infoRow(ctx.getString(R.string.pdf_label_remaining), money.format(remaining), body, bold);
            } else if (inv.getPaidAt() != null && !inv.getPaidAt().isEmpty()) {
                String method = methodText(ctx, inv.getPayMethod());
                String paidOn = formatDate(inv.getPaidAt()) + (method.isEmpty() ? "" : " · " + method);
                w.infoRow(ctx.getString(R.string.pdf_label_paid_at), paidOn, body, bold);
            }
        }
        w.y += 12;

        // Bảng khoản mục
        final float colItem = 130, colAmount = 120;
        final float colDetail = contentW - colItem - colAmount;
        final float xItem = MARGIN, xDetail = MARGIN + colItem, xAmount = MARGIN + colItem + colDetail;

        Runnable header = () -> {
            Paint bg = new Paint();
            bg.setColor(COLOR_HEADER_BG);
            w.canvas.drawRect(MARGIN, w.y, MARGIN + contentW, w.y + 24, bg);
            w.canvas.drawText(ctx.getString(R.string.pdf_col_item), xItem + 8, w.y + 16, bold);
            w.canvas.drawText(ctx.getString(R.string.pdf_col_detail), xDetail + 8, w.y + 16, bold);
            String h = ctx.getString(R.string.pdf_col_amount);
            w.canvas.drawText(h, xAmount + colAmount - 8 - bold.measureText(h), w.y + 16, bold);
            w.y += 24;
        };
        w.ensure(24 + 40);
        header.run();
        w.onNewPage = header; // từ đây, sang trang mới thì vẽ lại dòng tiêu đề bảng

        String roomDetail = ctx.getString(R.string.pdf_row_room_detail);
        String elecDetail = "", waterDetail = "";
        if (reading != null) {
            elecDetail = usageText(ctx, reading.getOldElectricity(), reading.getNewElectricity(),
                    MeterUsage.electric(reading), inv.getElectricityAmount(), R.string.pdf_unit_kwh, vi);
            waterDetail = usageText(ctx, reading.getOldWater(), reading.getNewWater(),
                    MeterUsage.water(reading), inv.getWaterAmount(), R.string.pdf_unit_m3, vi);
        }

        tableRow(w, ctx.getString(R.string.pdf_row_room), roomDetail, money.format(inv.getRoomAmount()),
                body, xItem, xDetail, xAmount, colItem, colDetail, colAmount);
        tableRow(w, ctx.getString(R.string.pdf_row_elec), elecDetail, money.format(inv.getElectricityAmount()),
                body, xItem, xDetail, xAmount, colItem, colDetail, colAmount);
        tableRow(w, ctx.getString(R.string.pdf_row_water), waterDetail, money.format(inv.getWaterAmount()),
                body, xItem, xDetail, xAmount, colItem, colDetail, colAmount);
        tableRow(w, ctx.getString(R.string.pdf_row_service), "", money.format(inv.getServiceAmount()),
                body, xItem, xDetail, xAmount, colItem, colDetail, colAmount);

        // Tổng cộng
        w.ensure(34);
        Paint totalBg = new Paint();
        totalBg.setColor(COLOR_HEADER_BG);
        w.canvas.drawRect(MARGIN, w.y, MARGIN + contentW, w.y + 30, totalBg);
        TextPaint totalPaint = paint(13f, true, COLOR_PRIMARY);
        w.canvas.drawText(ctx.getString(R.string.pdf_total), xItem + 8, w.y + 20, totalPaint);
        String totalText = money.format(inv.getTotalAmount());
        w.canvas.drawText(totalText, xAmount + colAmount - 8 - totalPaint.measureText(totalText), w.y + 20, totalPaint);
        w.y += 30 + 16;

        String payDay = landlord.get(LandlordInfo.PAY_DAY);
        if (!payDay.isEmpty()) {
            w.block(ctx.getString(R.string.pdf_pay_day, payDay), MARGIN, contentW, muted, Layout.Alignment.ALIGN_NORMAL);
        }
        String due = InvoiceCalculator.dueDate(inv, payDayRaw);
        if (due != null && st != InvoiceCalculator.Status.PAID) {
            w.block(ctx.getString(R.string.pdf_due, formatDate(due)), MARGIN, contentW, muted, Layout.Alignment.ALIGN_NORMAL);
        }

        w.finish();
        try {
            return write(ctx, w.doc, PdfFileNames.invoice(inv.getRoomNumber() != null ? inv.getRoomNumber() : roomName,
                    inv.getMonth(), inv.getYear()));
        } finally {
            w.doc.close();
        }
    }

    private static String methodText(Context ctx, String method) {
        if (InvoiceCalculator.METHOD_CASH.equals(method)) return ctx.getString(R.string.inv_method_cash);
        if (InvoiceCalculator.METHOD_TRANSFER.equals(method)) return ctx.getString(R.string.inv_method_transfer);
        if (InvoiceCalculator.METHOD_DEPOSIT.equals(method)) return ctx.getString(R.string.inv_method_deposit);
        return "";
    }

    // "Số cũ 120 · số mới 180\nDùng 60 kWh × 3.500đ"
    private static String usageText(Context ctx, int oldV, int newV, int used, double amount, int unitRes, Locale vi) {
        String meter = ctx.getString(R.string.pdf_meter_detail, oldV, newV);
        String unit = ctx.getString(unitRes);
        String usage;
        if (used > 0 && amount > 0) {
            String rate = String.format(vi, "%,.0f", amount / used);
            usage = ctx.getString(R.string.pdf_usage_rate, used, unit, rate);
        } else {
            usage = ctx.getString(R.string.pdf_usage, used, unit);
        }
        return meter + "\n" + usage;
    }

    private static void tableRow(PageWriter w, String item, String detail, String amount, TextPaint p,
                                 float xItem, float xDetail, float xAmount,
                                 float colItem, float colDetail, float colAmount) {
        StaticLayout l1 = layout(item, p, (int) colItem - 16, Layout.Alignment.ALIGN_NORMAL);
        StaticLayout l2 = layout(detail, p, (int) colDetail - 16, Layout.Alignment.ALIGN_NORMAL);
        float h = Math.max(Math.max(l1.getHeight(), l2.getHeight()), p.getTextSize() + 2) + 16;
        w.ensure(h);
        w.canvas.save();
        w.canvas.translate(xItem + 8, w.y + 8);
        l1.draw(w.canvas);
        w.canvas.restore();
        w.canvas.save();
        w.canvas.translate(xDetail + 8, w.y + 8);
        l2.draw(w.canvas);
        w.canvas.restore();
        w.canvas.drawText(amount, xAmount + colAmount - 8 - p.measureText(amount), w.y + 8 + p.getTextSize(), p);
        Paint line = new Paint();
        line.setColor(COLOR_LINE);
        line.setStrokeWidth(0.8f);
        w.canvas.drawLine(MARGIN, w.y + h, PAGE_W - MARGIN, w.y + h, line);
        w.y += h;
    }

    // ---------- Tiện ích dựng trang ----------

    private static class PageWriter {
        final Context ctx;
        final PdfDocument doc = new PdfDocument();
        PdfDocument.Page page;
        Canvas canvas;
        int pageNo = 0;
        float y;
        Runnable onNewPage;

        PageWriter(Context ctx) {
            this.ctx = ctx;
        }

        void newPage() {
            closePage();
            page = doc.startPage(new PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, ++pageNo).create());
            canvas = page.getCanvas();
            y = MARGIN;
        }

        // Hết chỗ thì sang trang mới (và vẽ lại dòng tiêu đề bảng nếu có)
        void ensure(float h) {
            if (y + h > PAGE_H - MARGIN - 20) {
                newPage();
                if (onNewPage != null) onNewPage.run();
            }
        }

        void block(String text, float x, int width, TextPaint p, Layout.Alignment align) {
            StaticLayout l = layout(text, p, width, align);
            ensure(l.getHeight());
            canvas.save();
            canvas.translate(x, y);
            l.draw(canvas);
            canvas.restore();
            y += l.getHeight() + 3;
        }

        void infoRow(String label, String value, TextPaint labelPaint, TextPaint valuePaint) {
            TextPaint lp = paint(10.5f, false, COLOR_MUTED);
            StaticLayout lv = layout(value == null ? "" : value, valuePaint, PAGE_W - 2 * MARGIN - 90, Layout.Alignment.ALIGN_NORMAL);
            ensure(lv.getHeight());
            canvas.drawText(label, MARGIN, y + valuePaint.getTextSize(), lp);
            canvas.save();
            canvas.translate(MARGIN + 90, y);
            lv.draw(canvas);
            canvas.restore();
            y += Math.max(lv.getHeight(), 14) + 5;
        }

        private void closePage() {
            if (page == null) return;
            TextPaint fp = paint(9f, false, COLOR_MUTED);
            String t = ctx.getString(R.string.pdf_page, pageNo);
            canvas.drawText(t, (PAGE_W - fp.measureText(t)) / 2f, PAGE_H - 22, fp);
            doc.finishPage(page);
            page = null;
        }

        void finish() {
            closePage();
        }
    }

    private static TextPaint paint(float size, boolean bold, int color) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(size);
        p.setColor(color);
        p.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        return p;
    }

    private static StaticLayout layout(String text, TextPaint p, int width, Layout.Alignment align) {
        String t = text == null ? "" : text;
        return StaticLayout.Builder.obtain(t, 0, t.length(), p, Math.max(width, 1))
                .setAlignment(align)
                .setLineSpacing(0f, 1.1f)
                .build();
    }

    private static String formatDate(String iso) {
        if (iso == null) return "";
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso);
            return d != null ? new SimpleDateFormat("dd/MM/yyyy", Locale.US).format(d) : iso;
        } catch (Exception e) {
            return iso;
        }
    }

    // Ghi vào cache/pdf/ (dọn file cũ trước), trả về file
    private static File write(Context context, PdfDocument document, String fileName) throws IOException {
        PdfActions.cleanOld(context);
        File file = new File(PdfActions.cacheDir(context), fileName);
        try (FileOutputStream out = new FileOutputStream(file)) {
            document.writeTo(out);
        }
        return file;
    }
}
