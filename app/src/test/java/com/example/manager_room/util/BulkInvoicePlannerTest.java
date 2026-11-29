package com.example.manager_room.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.manager_room.util.BulkInvoicePlanner.Action;
import com.example.manager_room.util.BulkInvoicePlanner.Existing;

import org.junit.Test;

public class BulkInvoicePlannerTest {
    private static final int NOW = 202611;

    private static Action ok(Existing e) {
        return BulkInvoicePlanner.decide(10, 2026, NOW, true, "2026-01-15", "t1", true, "t1", e);
    }

    @Test public void createWhenNothingExists() { assertEquals(Action.CREATE, ok(Existing.NONE)); }
    @Test public void updateWhenUnpaidInvoiceExists() { assertEquals(Action.UPDATE, ok(Existing.UNPAID)); }
    @Test public void lockedWhenHasPayment() { assertEquals(Action.LOCKED, ok(Existing.HAS_PAYMENT)); }

    @Test public void futurePeriod() {
        assertEquals(Action.FUTURE, BulkInvoicePlanner.decide(12, 2026, NOW, true, "2026-01-01", "t1", true, "t1", Existing.NONE));
        assertEquals(Action.FUTURE, BulkInvoicePlanner.decide(1, 2027, NOW, true, "2026-01-01", "t1", true, "t1", Existing.NONE));
    }

    @Test public void currentMonthIsNotFuture() {
        assertEquals(Action.CREATE, BulkInvoicePlanner.decide(11, 2026, NOW, true, "2026-01-01", "t1", true, "t1", Existing.NONE));
    }

    @Test public void noContractBeatsNoReading() {
        assertEquals(Action.NO_CONTRACT, BulkInvoicePlanner.decide(10, 2026, NOW, false, "", "", false, "", Existing.NONE));
    }

    @Test public void noReading() {
        assertEquals(Action.NO_READING, BulkInvoicePlanner.decide(10, 2026, NOW, true, "2026-01-15", "t1", false, null, Existing.NONE));
    }

    @Test public void beforeContractStartMonth() {
        assertEquals(Action.BEFORE_CONTRACT, BulkInvoicePlanner.decide(9, 2026, NOW, true, "2026-10-20", "t1", true, "t1", Existing.NONE));
        // đúng tháng bắt đầu hợp đồng thì được
        assertEquals(Action.CREATE, BulkInvoicePlanner.decide(10, 2026, NOW, true, "2026-10-20", "t1", true, "t1", Existing.NONE));
    }

    @Test public void badStartDateIsIgnored() {
        assertEquals(Action.CREATE, BulkInvoicePlanner.decide(10, 2026, NOW, true, "abc", "t1", true, "t1", Existing.NONE));
        assertEquals(Action.CREATE, BulkInvoicePlanner.decide(10, 2026, NOW, true, null, "t1", true, "t1", Existing.NONE));
    }

    @Test public void otherTenantReading() {
        assertEquals(Action.OTHER_TENANT, BulkInvoicePlanner.decide(10, 2026, NOW, true, "2026-01-15", "t1", true, "t2", Existing.NONE));
    }

    @Test public void blankReadingTenantIsAccepted() {
        assertEquals(Action.CREATE, BulkInvoicePlanner.decide(10, 2026, NOW, true, "2026-01-15", "t1", true, "", Existing.NONE));
        assertEquals(Action.CREATE, BulkInvoicePlanner.decide(10, 2026, NOW, true, "2026-01-15", "t1", true, null, Existing.NONE));
    }

    @Test public void otherTenantBeatsLocked() {
        assertEquals(Action.OTHER_TENANT, BulkInvoicePlanner.decide(10, 2026, NOW, true, "2026-01-15", "t1", true, "t2", Existing.HAS_PAYMENT));
    }

    @Test public void writesOnlyForCreateAndUpdate() {
        for (Action a : Action.values()) {
            assertEquals(a == Action.CREATE || a == Action.UPDATE, BulkInvoicePlanner.writes(a));
        }
        assertFalse(BulkInvoicePlanner.writes(Action.LOCKED));
    }

    @Test public void periodKeyOf() {
        assertEquals(202610, BulkInvoicePlanner.periodKeyOf("2026-10-20"));
        assertEquals(0, BulkInvoicePlanner.periodKeyOf("2026"));
        assertEquals(0, BulkInvoicePlanner.periodKeyOf("xxxx-yy-zz"));
        assertTrue(BulkInvoicePlanner.periodKeyOf(null) == 0);
    }
}
