package com.example.manager_room.util;

import com.example.manager_room.data.entity.Invoice;

import java.util.List;

/** Lọc hóa đơn theo phòng/kỳ và cộng tổng đã thu/còn nợ của bộ lọc (Phần 5B). Thuần Java. */
public final class InvoiceFilters {
    private InvoiceFilters() { }

    public static final int ANY = 0;   // "mọi phòng" hoặc "mọi kỳ" (month/year = 0)

    /** roomId rỗng/null = mọi phòng; month = 0 hoặc year = 0 = mọi kỳ. */
    public static boolean matches(Invoice inv, String roomId, int month, int year) {
        if (roomId != null && !roomId.isEmpty() && !roomId.equals(inv.getRoomId())) return false;
        if (month != ANY && inv.getMonth() != month) return false;
        return year == ANY || inv.getYear() == year;
    }

    public static final class Totals {
        public int count;
        public long collected;
        public long remaining;
    }

    public static Totals totals(List<Invoice> list) {
        Totals t = new Totals();
        for (Invoice inv : list) {
            t.count++;
            t.collected += InvoiceCalculator.collected(inv);
            t.remaining += InvoiceCalculator.remaining(inv);
        }
        return t;
    }
}
