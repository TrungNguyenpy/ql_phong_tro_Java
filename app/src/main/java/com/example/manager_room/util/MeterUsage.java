package com.example.manager_room.util;

import com.example.manager_room.data.entity.MeterReading;

/**
 * Công thức lượng điện/nước đã dùng, dùng chung cho hóa đơn, biểu đồ và lịch sử:
 * dùng = max(0, số mới - số cũ).
 */
public final class MeterUsage {
    private MeterUsage() { }

    public static int electric(MeterReading r) {
        return Math.max(0, r.getNewElectricity() - r.getOldElectricity());
    }

    public static int water(MeterReading r) {
        return Math.max(0, r.getNewWater() - r.getOldWater());
    }
}
