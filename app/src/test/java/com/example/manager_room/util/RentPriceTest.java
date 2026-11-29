package com.example.manager_room.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RentPriceTest {
    @Test
    public void contractPriceWins() {
        assertEquals(3_500_000, RentPrice.effective(3_500_000, 3_000_000), 0);
        assertEquals(2_000_000, RentPrice.effective(2_000_000, 3_000_000), 0);   // thấp hơn giá phòng vẫn theo hợp đồng
        assertEquals(0.5, RentPrice.effective(0.5, 3_000_000), 0);
    }

    @Test
    public void fallsBackToRoomPrice_onlyWhenContractNotPositive() {
        assertEquals(3_000_000, RentPrice.effective(0, 3_000_000), 0);
        assertEquals(3_000_000, RentPrice.effective(-1, 3_000_000), 0);
        assertEquals(3_000_000, RentPrice.effective(Double.NaN, 3_000_000), 0);
    }

    @Test
    public void noPriceAtAll() {
        assertEquals(0, RentPrice.effective(0, 0), 0);
        assertEquals(0, RentPrice.effective(-5, -5), 0);
        assertEquals(0, RentPrice.effective(Double.NaN, Double.NaN), 0);
        assertFalse(RentPrice.hasPrice(0, 0));
        assertTrue(RentPrice.hasPrice(0, 1));
        assertTrue(RentPrice.hasPrice(1, 0));
    }
}
