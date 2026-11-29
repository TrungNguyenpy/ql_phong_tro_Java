package com.example.manager_room.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.manager_room.data.entity.Invoice;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class InvoiceFiltersTest {
    private static Invoice inv(String room, int m, int y, double total, boolean paid, double paidAmount) {
        Invoice i = new Invoice();
        i.setRoomId(room);
        i.setMonth(m);
        i.setYear(y);
        i.setTotalAmount(total);
        i.setPaid(paid);
        i.setPaidAmount(paidAmount);
        return i;
    }

    @Test public void matchesAllWhenNoFilter() {
        assertTrue(InvoiceFilters.matches(inv("a", 3, 2026, 1, false, 0), null, 0, 0));
        assertTrue(InvoiceFilters.matches(inv("a", 3, 2026, 1, false, 0), "", 0, 0));
    }

    @Test public void filterByRoom() {
        Invoice i = inv("a", 3, 2026, 1, false, 0);
        assertTrue(InvoiceFilters.matches(i, "a", 0, 0));
        assertFalse(InvoiceFilters.matches(i, "b", 0, 0));
    }

    @Test public void filterByPeriod() {
        Invoice i = inv("a", 3, 2026, 1, false, 0);
        assertTrue(InvoiceFilters.matches(i, null, 3, 2026));
        assertFalse(InvoiceFilters.matches(i, null, 3, 2025));
        assertFalse(InvoiceFilters.matches(i, null, 4, 2026));
    }

    @Test public void filterByYearOnly() {
        Invoice i = inv("a", 3, 2026, 1, false, 0);
        assertTrue(InvoiceFilters.matches(i, null, 0, 2026));
        assertFalse(InvoiceFilters.matches(i, null, 0, 2025));
    }

    @Test public void combinedFilter() {
        Invoice i = inv("a", 3, 2026, 1, false, 0);
        assertTrue(InvoiceFilters.matches(i, "a", 3, 2026));
        assertFalse(InvoiceFilters.matches(i, "b", 3, 2026));
    }

    @Test public void totalsCollectedAndRemaining() {
        List<Invoice> list = new ArrayList<>();
        list.add(inv("a", 1, 2026, 3000000, false, 1000000));   // thu một phần
        list.add(inv("a", 2, 2026, 2000000, true, 0));          // hóa đơn cũ chỉ có paid = true
        list.add(inv("b", 2, 2026, 500000, false, 0));          // chưa thu
        InvoiceFilters.Totals t = InvoiceFilters.totals(list);
        assertEquals(3, t.count);
        assertEquals(3000000L, t.collected);
        assertEquals(2500000L, t.remaining);
    }

    @Test public void totalsEmpty() {
        InvoiceFilters.Totals t = InvoiceFilters.totals(new ArrayList<>());
        assertEquals(0, t.count);
        assertEquals(0L, t.collected);
        assertEquals(0L, t.remaining);
    }
}
