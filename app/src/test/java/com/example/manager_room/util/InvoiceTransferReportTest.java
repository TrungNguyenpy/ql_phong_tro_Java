package com.example.manager_room.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.manager_room.data.entity.Invoice;

import org.junit.Test;

import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;

/**
 * Hàm "được báo chuyển khoản" phải khớp {@code tenantReportOk()} trong firestore.rules:
 * paid != true && paidAmount < totalAmount - 1 && payMethod != DEPOSIT.
 */
public class InvoiceTransferReportTest {

    private static Invoice invoice(boolean paid, double paidAmount, double total, String method) {
        Invoice i = new Invoice();
        i.setPaid(paid);
        i.setPaidAmount(paidAmount);
        i.setTotalAmount(total);
        i.setPayMethod(method);
        return i;
    }

    // ---------- canReportTransfer ----------
    @Test
    public void unpaid_canReport() {
        assertTrue(InvoiceCalculator.canReportTransfer(invoice(false, 0, 3_550_000, "")));
    }

    @Test
    public void partiallyPaid_canStillReport() {
        // đã thu một phần vẫn báo được (yêu cầu của chủ trọ)
        assertTrue(InvoiceCalculator.canReportTransfer(invoice(false, 1_000_000, 3_550_000, "CASH")));
        assertTrue(InvoiceCalculator.canReportTransfer(invoice(false, 3_549_000, 3_550_000, "TRANSFER")));
    }

    @Test
    public void fullyPaid_cannotReport() {
        assertFalse(InvoiceCalculator.canReportTransfer(invoice(true, 3_550_000, 3_550_000, "CASH")));
        // hóa đơn cũ chỉ có paid = true, paidAmount = 0
        assertFalse(InvoiceCalculator.canReportTransfer(invoice(true, 0, 3_550_000, "")));
        // paidAmount đã đủ nhưng cờ paid chưa bật: Rules chặn bằng paidAmount < total - 1
        assertFalse(InvoiceCalculator.canReportTransfer(invoice(false, 3_550_000, 3_550_000, "CASH")));
    }

    @Test
    public void toleranceOfOneDong_matchesRules() {
        // paidAmount = total - 1 => KHÔNG được (không nhỏ hơn total - 1); total - 2 => được
        assertFalse(InvoiceCalculator.canReportTransfer(invoice(false, 999, 1000, "")));
        assertTrue(InvoiceCalculator.canReportTransfer(invoice(false, 998, 1000, "")));
        // tổng lẻ của hóa đơn cũ
        assertFalse(InvoiceCalculator.canReportTransfer(invoice(false, 1234, 1234.5, "")));
        assertTrue(InvoiceCalculator.canReportTransfer(invoice(false, 1000, 1234.5, "")));
    }

    @Test
    public void depositInvoice_cannotReport() {
        assertFalse(InvoiceCalculator.canReportTransfer(invoice(false, 0, 2_000_000, "DEPOSIT")));
        assertFalse(InvoiceCalculator.canReportTransfer(invoice(true, 2_000_000, 2_000_000, "DEPOSIT")));
    }

    @Test
    public void zeroTotal_cannotReport() {
        assertFalse(InvoiceCalculator.canReportTransfer(invoice(false, 0, 0, "")));
    }

    @Test
    public void legacyInvoiceWithoutNewFields_isHandled() {
        Invoice legacy = new Invoice();   // chỉ có giá trị mặc định
        legacy.setTotalAmount(2_000_000);
        assertTrue(InvoiceCalculator.canReportTransfer(legacy));
        assertFalse(InvoiceCalculator.hasTransferReport(legacy));
        assertEquals("", legacy.getTransferReportedAt());
        assertEquals("", legacy.getTransferNote());
        assertFalse(InvoiceCalculator.showTransferReport(legacy));
    }

    // ---------- hasTransferReport / showTransferReport ----------
    @Test
    public void hasTransferReport_blankAndNull() {
        assertFalse(InvoiceCalculator.hasTransferReport((String) null));
        assertFalse(InvoiceCalculator.hasTransferReport(""));
        assertFalse(InvoiceCalculator.hasTransferReport("   "));
        assertTrue(InvoiceCalculator.hasTransferReport("2026-11-29 10:15"));
    }

    @Test
    public void setters_treatNullAsEmpty() {
        Invoice i = new Invoice();
        i.setTransferReportedAt(null);
        i.setTransferNote(null);
        assertEquals("", i.getTransferReportedAt());
        assertEquals("", i.getTransferNote());
    }

    @Test
    public void showTransferReport_hiddenOncePaidInFull() {
        Invoice i = invoice(false, 0, 1_000_000, "");
        i.setTransferReportedAt("2026-11-29 10:15");
        assertTrue(InvoiceCalculator.showTransferReport(i));
        i.setPaid(true);   // chủ trọ thu đủ nhưng báo cáo cũ còn sót
        assertFalse(InvoiceCalculator.showTransferReport(i));
    }

    @Test
    public void reportDoesNotChangeStatusOrMoney() {
        Invoice i = invoice(false, 0, 1_000_000, "");
        i.setMonth(11);
        i.setYear(2026);
        InvoiceCalculator.Status before = InvoiceCalculator.status(i, "5", "2026-12-01");
        long remainingBefore = InvoiceCalculator.remaining(i);
        i.setTransferReportedAt("2026-11-30 08:00");
        i.setTransferNote("Đã chuyển 1.000.000đ");
        assertEquals(before, InvoiceCalculator.status(i, "5", "2026-12-01"));
        assertEquals(remainingBefore, InvoiceCalculator.remaining(i));
        assertFalse(i.isPaid());
    }

    // ---------- Ghi chú ----------
    @Test
    public void note_lengthLimitMatchesRules() {
        StringBuilder s200 = new StringBuilder();
        for (int k = 0; k < 200; k++) s200.append('a');
        assertTrue(InvoiceCalculator.isValidTransferNote(s200.toString()));
        assertTrue(InvoiceCalculator.isValidTransferNote(""));
        assertFalse(InvoiceCalculator.isValidTransferNote(s200 + "a"));
        assertFalse(InvoiceCalculator.isValidTransferNote(null));
    }

    @Test
    public void note_vietnameseTextAndTrim() {
        String raw = "  Đã chuyển khoản qua Vietcombank, nội dung: P104 T11  ";
        String n = InvoiceCalculator.normalizeTransferNote(raw);
        assertEquals("Đã chuyển khoản qua Vietcombank, nội dung: P104 T11", n);
        assertTrue(InvoiceCalculator.isValidTransferNote(n));
        assertEquals("", InvoiceCalculator.normalizeTransferNote(null));
    }

    // ---------- Thời điểm ----------
    @Test
    public void stamp_formatAndValidation() {
        Date d = new GregorianCalendar(2026, Calendar.NOVEMBER, 29, 9, 5).getTime();
        String stamp = InvoiceCalculator.transferStamp(d);
        assertEquals("2026-11-29 09:05", stamp);
        assertTrue(InvoiceCalculator.isValidTransferStamp(stamp));
        assertTrue(InvoiceCalculator.isValidTransferStamp(InvoiceCalculator.transferStampNow()));
        assertFalse(InvoiceCalculator.isValidTransferStamp(""));
        assertFalse(InvoiceCalculator.isValidTransferStamp(null));
        assertFalse(InvoiceCalculator.isValidTransferStamp("2026-11-29"));
        assertFalse(InvoiceCalculator.isValidTransferStamp("2026-11-29 09:05:00"));
        assertFalse(InvoiceCalculator.isValidTransferStamp("29/11/2026 09:05"));
    }
}
