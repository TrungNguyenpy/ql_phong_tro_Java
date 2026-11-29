package com.example.manager_room.util;

import com.example.manager_room.data.entity.Invoice;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Phép tính hóa đơn thuần Java (không phụ thuộc Android/Firestore, test được bằng JUnit thường):
 * tính tiền, làm tròn, số đã thu / còn nợ, hạn thanh toán và trạng thái 4 mức.
 *
 * Quy ước tiền: đồng, số nguyên (làm tròn từng khoản bằng Math.round).
 * Quy ước ngày: chuỗi "yyyy-MM-dd" (so sánh theo thứ tự chữ là đúng thứ tự thời gian).
 *
 * Mô hình thanh toán (Phần 5A): trường {@code paid} nghĩa là ĐÃ THU ĐỦ; {@code paidAmount} là số
 * đã thu cộng dồn (0 mặc định). Hóa đơn cũ chỉ có {@code paid = true} (paidAmount = 0) vẫn được coi
 * là đã thu đủ.
 */
public final class InvoiceCalculator {
    private InvoiceCalculator() { }

    public static final String METHOD_CASH = "CASH";
    public static final String METHOD_TRANSFER = "TRANSFER";
    public static final String METHOD_DEPOSIT = "DEPOSIT";   // trừ vào tiền cọc khi trả phòng

    public enum Status { UNPAID, OVERDUE, PARTIAL, PAID }

    public enum PaymentError { NONE, NOT_POSITIVE, ALREADY_PAID, EXCEEDS_REMAINING }

    /** Các khoản của hóa đơn, mỗi khoản đã làm tròn đến đồng; total = tổng các khoản đã làm tròn. */
    public static final class Amounts {
        public final long room, electricity, water, service, total;

        Amounts(long room, long electricity, long water, long service) {
            this.room = room;
            this.electricity = electricity;
            this.water = water;
            this.service = service;
            this.total = room + electricity + water + service;
        }
    }

    /** Kết quả ghi nhận một khoản thu. */
    public static final class Payment {
        public final PaymentError error;
        public final long newPaidAmount;   // số đã thu cộng dồn sau khoản này
        public final boolean fullyPaid;

        Payment(PaymentError error, long newPaidAmount, boolean fullyPaid) {
            this.error = error;
            this.newPaidAmount = newPaidAmount;
            this.fullyPaid = fullyPaid;
        }

        public boolean ok() { return error == PaymentError.NONE; }
    }

    // ---------- Tính tiền ----------
    public static Amounts compute(double roomPrice, int electricUsage, double electricRate,
                                  int waterUsage, double waterRate, double serviceFee) {
        return new Amounts(
                Math.round(roomPrice),
                Math.round(electricUsage * electricRate),
                Math.round(waterUsage * waterRate),
                Math.round(serviceFee));
    }

    // ---------- Đã thu / còn nợ ----------
    public static long total(double totalAmount) {
        return Math.max(0L, Math.round(totalAmount));
    }

    /** Số đã thu: đã thu đủ thì bằng tổng; chưa thì lấy paidAmount (kẹp trong 0..tổng). */
    public static long collected(boolean paid, double paidAmount, double totalAmount) {
        long total = total(totalAmount);
        if (paid) return total;
        long c = Math.round(paidAmount);
        if (c < 0) return 0L;
        return Math.min(c, total);
    }

    public static long remaining(boolean paid, double paidAmount, double totalAmount) {
        return total(totalAmount) - collected(paid, paidAmount, totalAmount);
    }

    public static long collected(Invoice inv) {
        return collected(inv.isPaid(), inv.getPaidAmount(), inv.getTotalAmount());
    }

    public static long remaining(Invoice inv) {
        return remaining(inv.isPaid(), inv.getPaidAmount(), inv.getTotalAmount());
    }

    // ---------- Hạn thanh toán ----------
    /** Ngày thanh toán hằng tháng hợp lệ (1-31) hoặc -1 nếu trống/sai. Chỉ nhận số nguyên 1-2 chữ số. */
    public static int parsePayDay(String raw) {
        if (raw == null) return -1;
        String t = raw.trim();
        if (t.isEmpty() || t.length() > 2) return -1;
        for (int i = 0; i < t.length(); i++) {
            if (t.charAt(i) < '0' || t.charAt(i) > '9') return -1;
        }
        int v = Integer.parseInt(t);
        return v >= 1 && v <= 31 ? v : -1;
    }

    /**
     * Hạn thanh toán của hóa đơn kỳ month/year = ngày pay_day của THÁNG SAU kỳ đó, kẹp theo số ngày
     * của tháng (vd pay_day 31, tháng 2 → ngày 28/29). Trả về null nếu pay_day trống/không hợp lệ
     * hoặc kỳ không hợp lệ (khi đó không tính quá hạn).
     */
    public static String dueDate(int month, int year, String payDayRaw) {
        int day = parsePayDay(payDayRaw);
        if (day < 0 || month < 1 || month > 12 || year < 1) return null;
        int dueMonth = month == 12 ? 1 : month + 1;
        int dueYear = month == 12 ? year + 1 : year;
        int d = Math.min(day, daysInMonth(dueYear, dueMonth));
        return String.format(Locale.US, "%04d-%02d-%02d", dueYear, dueMonth, d);
    }

    public static String dueDate(Invoice inv, String payDayRaw) {
        return dueDate(inv.getMonth(), inv.getYear(), payDayRaw);
    }

    static int daysInMonth(int year, int month) {
        switch (month) {
            case 2:
                return isLeap(year) ? 29 : 28;
            case 4: case 6: case 9: case 11:
                return 30;
            default:
                return 31;
        }
    }

    static boolean isLeap(int y) {
        return (y % 4 == 0 && y % 100 != 0) || y % 400 == 0;
    }

    public static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    // ---------- Trạng thái 4 mức ----------
    /**
     * PAID: đã thu đủ. Còn nợ thì: OVERDUE nếu hôm nay SAU hạn (đúng ngày hạn vẫn chưa quá hạn);
     * ngược lại PARTIAL nếu đã thu một phần; còn lại UNPAID. Quá hạn ưu tiên hơn thu một phần
     * (giao diện vẫn hiện số đã thu / còn nợ).
     */
    public static Status status(boolean paid, double paidAmount, double totalAmount,
                                int month, int year, String payDayRaw, String today) {
        long total = total(totalAmount);
        long collected = collected(paid, paidAmount, totalAmount);
        if (paid || (total > 0 && collected >= total)) return Status.PAID;
        String due = dueDate(month, year, payDayRaw);
        if (due != null && today != null && today.compareTo(due) > 0) return Status.OVERDUE;
        if (collected > 0) return Status.PARTIAL;
        return Status.UNPAID;
    }

    public static Status status(Invoice inv, String payDayRaw, String today) {
        return status(inv.isPaid(), inv.getPaidAmount(), inv.getTotalAmount(),
                inv.getMonth(), inv.getYear(), payDayRaw, today);
    }

    // ---------- Ghi nhận / hoàn tác thanh toán ----------
    public static Payment applyPayment(boolean paid, double paidAmount, double totalAmount, long amount) {
        long collected = collected(paid, paidAmount, totalAmount);
        long remaining = total(totalAmount) - collected;
        if (remaining <= 0) return new Payment(PaymentError.ALREADY_PAID, collected, true);
        if (amount <= 0) return new Payment(PaymentError.NOT_POSITIVE, collected, false);
        if (amount > remaining) return new Payment(PaymentError.EXCEEDS_REMAINING, collected, false);
        long now = collected + amount;
        return new Payment(PaymentError.NONE, now, now == total(totalAmount));
    }

    /** Hoàn tác được khi đã có tiền thu và không phải khoản trừ vào cọc (khớp Rules). */
    public static boolean canUndo(boolean paid, double paidAmount, double totalAmount, String payMethod) {
        return collected(paid, paidAmount, totalAmount) > 0 && !METHOD_DEPOSIT.equals(payMethod);
    }

    public static boolean canUndo(Invoice inv) {
        return canUndo(inv.isPaid(), inv.getPaidAmount(), inv.getTotalAmount(), inv.getPayMethod());
    }

    public static boolean isValidMethod(String m) {
        return METHOD_CASH.equals(m) || METHOD_TRANSFER.equals(m) || METHOD_DEPOSIT.equals(m);
    }

    // ---------- Báo chuyển khoản của người thuê (Phần 6A) ----------
    // Báo chuyển khoản CHỈ là thông báo: không đổi paid/paidAmount/trạng thái 4 mức.

    /** Số ký tự tối đa của ghi chú (khớp Rules: transferNote.size() <= 200). */
    public static final int TRANSFER_NOTE_MAX = 200;

    /** Định dạng thời điểm báo, lưu thành chuỗi (khớp regex trong Rules). */
    public static final String TRANSFER_STAMP_PATTERN = "yyyy-MM-dd HH:mm";

    /**
     * Người thuê được báo / hủy báo chuyển khoản khi hóa đơn CHƯA THU ĐỦ (chưa thu hoặc đã thu một
     * phần đều được) và không phải khoản trừ cọc. PHẢI khớp {@code tenantReportOk()} trong
     * firestore.rules: {@code paid != true && paidAmount < totalAmount - 1 && payMethod != DEPOSIT}
     * (cùng sai số 1 đồng), dùng số liệu thô để không lệch với Rules khi tổng tiền có phần lẻ.
     */
    public static boolean canReportTransfer(boolean paid, double paidAmount, double totalAmount,
                                            String payMethod) {
        return !paid && !METHOD_DEPOSIT.equals(payMethod) && paidAmount < totalAmount - 1;
    }

    public static boolean canReportTransfer(Invoice inv) {
        return canReportTransfer(inv.isPaid(), inv.getPaidAmount(), inv.getTotalAmount(), inv.getPayMethod());
    }

    /** Hóa đơn đang có báo chuyển khoản (chuỗi thời điểm khác rỗng). */
    public static boolean hasTransferReport(String reportedAt) {
        return reportedAt != null && !reportedAt.trim().isEmpty();
    }

    public static boolean hasTransferReport(Invoice inv) {
        return hasTransferReport(inv.getTransferReportedAt());
    }

    /**
     * Báo cáo còn cần hiển thị: có báo và hóa đơn vẫn chưa thu đủ. Khi chủ trọ ghi nhận thu đủ, báo
     * cáo cũ (nếu còn sót) bị ẩn; ghi nhận thu cũng tự xóa báo cáo.
     */
    public static boolean showTransferReport(Invoice inv) {
        return hasTransferReport(inv) && canReportTransfer(inv);
    }

    /** Cắt khoảng trắng hai đầu; null thành "". */
    public static String normalizeTransferNote(String raw) {
        return raw == null ? "" : raw.trim();
    }

    public static boolean isValidTransferNote(String note) {
        return note != null && note.length() <= TRANSFER_NOTE_MAX;
    }

    /** Chuỗi thời điểm hợp lệ: "yyyy-MM-dd HH:mm" (đúng regex của Rules). */
    public static boolean isValidTransferStamp(String stamp) {
        return stamp != null && stamp.matches("^[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}$");
    }

    public static String transferStamp(Date when) {
        return new SimpleDateFormat(TRANSFER_STAMP_PATTERN, Locale.US).format(when);
    }

    public static String transferStampNow() {
        return transferStamp(new Date());
    }
}
