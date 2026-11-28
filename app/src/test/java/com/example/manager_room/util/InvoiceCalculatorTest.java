package com.example.manager_room.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.util.InvoiceCalculator.Amounts;
import com.example.manager_room.util.InvoiceCalculator.Payment;
import com.example.manager_room.util.InvoiceCalculator.PaymentError;
import com.example.manager_room.util.InvoiceCalculator.Status;

import org.junit.Test;

/** Gọi trực tiếp InvoiceCalculator (code thật dùng trong ứng dụng), không dùng bản sao công thức. */
public class InvoiceCalculatorTest {

    // ---------- Làm tròn từng khoản ----------
    @Test
    public void compute_roundsEachItemThenSums() {
        // 1 x 2,4 = 2,4 -> 2 (điện); 1 x 2,4 -> 2 (nước); tổng 4 (làm tròn tổng sẽ ra 5)
        Amounts a = InvoiceCalculator.compute(0, 1, 2.4, 1, 2.4, 0);
        assertEquals(2, a.electricity);
        assertEquals(2, a.water);
        assertEquals(4, a.total);
    }

    @Test
    public void compute_halfRoundsUp() {
        Amounts a = InvoiceCalculator.compute(2999999.5, 3, 3500.5, 0, 0, 100000.4);
        assertEquals(3000000, a.room);        // .5 làm tròn lên
        assertEquals(10502, a.electricity);   // 3 x 3500,5 = 10501,5
        assertEquals(100000, a.service);      // .4 làm tròn xuống
        assertEquals(3000000 + 10502 + 0 + 100000, a.total);
    }

    @Test
    public void compute_typicalInvoice() {
        // phòng 3.000.000; điện 100 x 3.500; nước 10 x 10.000; dịch vụ 100.000
        Amounts a = InvoiceCalculator.compute(3000000, 100, 3500, 10, 10000, 100000);
        assertEquals(350000, a.electricity);
        assertEquals(100000, a.water);
        assertEquals(3550000, a.total);
    }

    @Test
    public void compute_zeroUsage() {
        Amounts a = InvoiceCalculator.compute(2500000, 0, 3500, 0, 10000, 0);
        assertEquals(0, a.electricity);
        assertEquals(0, a.water);
        assertEquals(2500000, a.total);
    }

    // ---------- Hạn thanh toán ----------
    @Test
    public void dueDate_isPayDayOfNextMonth() {
        assertEquals("2026-12-05", InvoiceCalculator.dueDate(11, 2026, "5"));
        assertEquals("2026-12-05", InvoiceCalculator.dueDate(11, 2026, "05"));
        assertEquals("2026-12-05", InvoiceCalculator.dueDate(11, 2026, " 5 "));
    }

    @Test
    public void dueDate_decemberRollsToNextYear() {
        assertEquals("2027-01-10", InvoiceCalculator.dueDate(12, 2026, "10"));
    }

    @Test
    public void dueDate_payDay31ClampedToShortMonths() {
        assertEquals("2026-02-28", InvoiceCalculator.dueDate(1, 2026, "31"));   // tháng 2 thường
        assertEquals("2028-02-29", InvoiceCalculator.dueDate(1, 2028, "31"));   // năm nhuận
        assertEquals("2100-02-28", InvoiceCalculator.dueDate(1, 2100, "30"));   // 2100 không nhuận
        assertEquals("2000-02-29", InvoiceCalculator.dueDate(1, 2000, "31"));   // 2000 nhuận
        assertEquals("2026-04-30", InvoiceCalculator.dueDate(3, 2026, "31"));   // tháng 30 ngày
        assertEquals("2026-05-31", InvoiceCalculator.dueDate(4, 2026, "31"));   // tháng 31 ngày giữ nguyên
        assertEquals("2026-11-30", InvoiceCalculator.dueDate(10, 2026, "31"));
    }

    @Test
    public void dueDate_blankOrInvalidPayDayIsNull() {
        assertNull(InvoiceCalculator.dueDate(11, 2026, null));
        assertNull(InvoiceCalculator.dueDate(11, 2026, ""));
        assertNull(InvoiceCalculator.dueDate(11, 2026, "   "));
        assertNull(InvoiceCalculator.dueDate(11, 2026, "abc"));
        assertNull(InvoiceCalculator.dueDate(11, 2026, "ngày 5"));
        assertNull(InvoiceCalculator.dueDate(11, 2026, "0"));
        assertNull(InvoiceCalculator.dueDate(11, 2026, "32"));
        assertNull(InvoiceCalculator.dueDate(11, 2026, "-1"));
        assertNull(InvoiceCalculator.dueDate(11, 2026, "1.5"));
        assertNull(InvoiceCalculator.dueDate(11, 2026, "123"));
    }

    @Test
    public void dueDate_invalidPeriodIsNull() {
        assertNull(InvoiceCalculator.dueDate(0, 2026, "5"));
        assertNull(InvoiceCalculator.dueDate(13, 2026, "5"));
        assertNull(InvoiceCalculator.dueDate(11, 0, "5"));
    }

    @Test
    public void parsePayDay_bounds() {
        assertEquals(1, InvoiceCalculator.parsePayDay("1"));
        assertEquals(31, InvoiceCalculator.parsePayDay("31"));
        assertEquals(-1, InvoiceCalculator.parsePayDay("0"));
        assertEquals(-1, InvoiceCalculator.parsePayDay("32"));
        assertEquals(-1, InvoiceCalculator.parsePayDay(null));
    }

    // ---------- Trạng thái 4 mức ----------
    // Hóa đơn kỳ 11/2026, pay_day 5 -> hạn 2026-12-05
    private static Status st(boolean paid, double paidAmount, double total, String payDay, String today) {
        return InvoiceCalculator.status(paid, paidAmount, total, 11, 2026, payDay, today);
    }

    @Test
    public void status_unpaidBeforeAndOnDueDate() {
        assertEquals(Status.UNPAID, st(false, 0, 1000, "5", "2026-11-30"));
        assertEquals(Status.UNPAID, st(false, 0, 1000, "5", "2026-12-05"));   // đúng ngày hạn: chưa quá hạn
    }

    @Test
    public void status_overdueAfterDueDate() {
        assertEquals(Status.OVERDUE, st(false, 0, 1000, "5", "2026-12-06"));
        assertEquals(Status.OVERDUE, st(false, 0, 1000, "5", "2027-03-01"));
    }

    @Test
    public void status_partialBeforeDue_andOverdueTakesPrecedenceAfter() {
        assertEquals(Status.PARTIAL, st(false, 400, 1000, "5", "2026-12-01"));
        assertEquals(Status.OVERDUE, st(false, 400, 1000, "5", "2026-12-20"));
    }

    @Test
    public void status_paidNeverOverdue() {
        assertEquals(Status.PAID, st(true, 1000, 1000, "5", "2030-01-01"));
    }

    @Test
    public void status_paidAmountCoversTotalCountsAsPaid() {
        assertEquals(Status.PAID, st(false, 1000, 1000, "5", "2030-01-01"));
        assertEquals(Status.PAID, st(false, 5000, 1000, "5", "2030-01-01"));   // thừa: kẹp về tổng
    }

    @Test
    public void status_invalidOrBlankPayDayNeverOverdue() {
        assertEquals(Status.UNPAID, st(false, 0, 1000, "", "2035-01-01"));
        assertEquals(Status.UNPAID, st(false, 0, 1000, null, "2035-01-01"));
        assertEquals(Status.UNPAID, st(false, 0, 1000, "40", "2035-01-01"));
        assertEquals(Status.PARTIAL, st(false, 300, 1000, "abc", "2035-01-01"));
    }

    @Test
    public void status_payDay31InShortMonth() {
        // kỳ 1/2026, pay_day 31 -> hạn 2026-02-28
        assertEquals(Status.UNPAID,
                InvoiceCalculator.status(false, 0, 1000, 1, 2026, "31", "2026-02-28"));
        assertEquals(Status.OVERDUE,
                InvoiceCalculator.status(false, 0, 1000, 1, 2026, "31", "2026-03-01"));
    }

    @Test
    public void status_nullTodayIsNotOverdue() {
        assertEquals(Status.UNPAID, st(false, 0, 1000, "5", null));
    }

    // ---------- Còn nợ / đã thu ----------
    @Test
    public void remaining_unpaidPartialPaid() {
        assertEquals(1000, InvoiceCalculator.remaining(false, 0, 1000));
        assertEquals(600, InvoiceCalculator.remaining(false, 400, 1000));
        assertEquals(0, InvoiceCalculator.remaining(true, 0, 1000));
        assertEquals(400, InvoiceCalculator.collected(false, 400, 1000));
        assertEquals(1000, InvoiceCalculator.collected(true, 0, 1000));
    }

    @Test
    public void collected_clampsOutOfRangeValues() {
        assertEquals(1000, InvoiceCalculator.collected(false, 99999, 1000));
        assertEquals(0, InvoiceCalculator.collected(false, -50, 1000));
        assertEquals(0, InvoiceCalculator.remaining(false, 99999, 1000));
    }

    @Test
    public void legacyInvoice_onlyPaidTrue_isFullyPaid() {
        // Hóa đơn tạo trước Phần 5A: chỉ có paid = true, không có paidAmount/paidAt/payMethod
        Invoice legacy = new Invoice();
        legacy.setTotalAmount(3550000);
        legacy.setPaid(true);
        assertEquals(0, legacy.getPaidAmount(), 0.0);
        assertEquals("", legacy.getPaidAt());
        assertEquals("", legacy.getPayMethod());
        assertEquals(3550000, InvoiceCalculator.collected(legacy));
        assertEquals(0, InvoiceCalculator.remaining(legacy));
        assertEquals(Status.PAID, InvoiceCalculator.status(legacy, "5", "2035-01-01"));
        assertTrue(InvoiceCalculator.canUndo(legacy));   // chưa có hình thức -> hoàn tác được
    }

    @Test
    public void legacyInvoice_unpaid_isUnpaidWithFullRemaining() {
        Invoice legacy = new Invoice();
        legacy.setMonth(11);
        legacy.setYear(2026);
        legacy.setTotalAmount(2000000);
        assertEquals(2000000, InvoiceCalculator.remaining(legacy));
        assertEquals(Status.UNPAID, InvoiceCalculator.status(legacy, "5", "2026-12-05"));
        assertEquals(Status.OVERDUE, InvoiceCalculator.status(legacy, "5", "2026-12-06"));
        assertEquals("2026-12-05", InvoiceCalculator.dueDate(legacy, "5"));
        assertFalse(InvoiceCalculator.canUndo(legacy));
    }

    @Test
    public void fractionalLegacyTotal_roundedToWholeDong() {
        assertEquals(1235, InvoiceCalculator.remaining(false, 0, 1234.5));
        Payment p = InvoiceCalculator.applyPayment(false, 0, 1234.5, 1235);
        assertTrue(p.ok());
        assertTrue(p.fullyPaid);
    }

    // ---------- Ghi nhận thanh toán ----------
    @Test
    public void applyPayment_partialThenRest() {
        Payment p1 = InvoiceCalculator.applyPayment(false, 0, 1000, 400);
        assertTrue(p1.ok());
        assertFalse(p1.fullyPaid);
        assertEquals(400, p1.newPaidAmount);

        Payment p2 = InvoiceCalculator.applyPayment(false, p1.newPaidAmount, 1000, 600);
        assertTrue(p2.ok());
        assertTrue(p2.fullyPaid);
        assertEquals(1000, p2.newPaidAmount);
    }

    @Test
    public void applyPayment_rejectsBadAmounts() {
        assertEquals(PaymentError.NOT_POSITIVE, InvoiceCalculator.applyPayment(false, 0, 1000, 0).error);
        assertEquals(PaymentError.NOT_POSITIVE, InvoiceCalculator.applyPayment(false, 0, 1000, -5).error);
        assertEquals(PaymentError.EXCEEDS_REMAINING, InvoiceCalculator.applyPayment(false, 400, 1000, 601).error);
        assertEquals(PaymentError.ALREADY_PAID, InvoiceCalculator.applyPayment(true, 0, 1000, 100).error);
        assertEquals(PaymentError.ALREADY_PAID, InvoiceCalculator.applyPayment(false, 1000, 1000, 1).error);
    }

    @Test
    public void applyPayment_exactRemainingIsFull() {
        Payment p = InvoiceCalculator.applyPayment(false, 250, 1000, 750);
        assertTrue(p.ok());
        assertTrue(p.fullyPaid);
        assertEquals(1000, p.newPaidAmount);
    }

    // ---------- Hoàn tác / hình thức ----------
    @Test
    public void canUndo_rules() {
        assertTrue(InvoiceCalculator.canUndo(true, 1000, 1000, InvoiceCalculator.METHOD_CASH));
        assertTrue(InvoiceCalculator.canUndo(false, 300, 1000, InvoiceCalculator.METHOD_TRANSFER));
        assertFalse(InvoiceCalculator.canUndo(true, 1000, 1000, InvoiceCalculator.METHOD_DEPOSIT));
        assertFalse(InvoiceCalculator.canUndo(false, 0, 1000, ""));
    }

    @Test
    public void isValidMethod_onlyKnownValues() {
        assertTrue(InvoiceCalculator.isValidMethod("CASH"));
        assertTrue(InvoiceCalculator.isValidMethod("TRANSFER"));
        assertTrue(InvoiceCalculator.isValidMethod("DEPOSIT"));
        assertFalse(InvoiceCalculator.isValidMethod(""));
        assertFalse(InvoiceCalculator.isValidMethod(null));
        assertFalse(InvoiceCalculator.isValidMethod("cash"));
    }

    @Test
    public void today_hasIsoFormat() {
        assertTrue(InvoiceCalculator.today().matches("\\d{4}-\\d{2}-\\d{2}"));
    }
}
