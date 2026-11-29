package com.example.manager_room.util;

/**
 * Quyết định cho từng phòng khi tạo hóa đơn hàng loạt theo kỳ (Phần 5B).
 * Thuần Java (không Android) để kiểm thử. Thứ tự kiểm tra GIỐNG
 * AdminViewModel.createOrUpdateInvoice để bản xem trước khớp với kết quả ghi thật.
 */
public final class BulkInvoicePlanner {
    private BulkInvoicePlanner() { }

    public enum Existing { NONE, UNPAID, HAS_PAYMENT }

    public enum Action {
        CREATE,          // chưa có hóa đơn kỳ này: sẽ tạo mới
        UPDATE,          // đã có hóa đơn chưa thu tiền: sẽ cập nhật lại theo số liệu hiện tại
        LOCKED,          // đã có tiền thu: bị khóa, bỏ qua
        FUTURE,          // kỳ ở tương lai
        NO_CONTRACT,     // không có hợp đồng hiệu lực
        NO_READING,      // chưa ghi điện nước kỳ này
        BEFORE_CONTRACT, // kỳ nằm trước tháng bắt đầu hợp đồng
        OTHER_TENANT     // số liệu kỳ này thuộc người thuê khác
    }

    /** true nếu hành động sẽ ghi hóa đơn (tạo mới hoặc cập nhật). */
    public static boolean writes(Action a) {
        return a == Action.CREATE || a == Action.UPDATE;
    }

    /** "yyyy-MM-dd" -> năm*100 + tháng; 0 nếu sai định dạng. */
    public static int periodKeyOf(String isoDate) {
        try {
            if (isoDate == null || isoDate.length() < 7) return 0;
            return Integer.parseInt(isoDate.substring(0, 4)) * 100 + Integer.parseInt(isoDate.substring(5, 7));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static Action decide(int month, int year, int nowKey,
                                boolean hasContract, String contractStartDate, String contractTenantId,
                                boolean hasReading, String readingTenantId, Existing existing) {
        int periodKey = year * 100 + month;
        if (periodKey > nowKey) return Action.FUTURE;
        if (!hasContract) return Action.NO_CONTRACT;
        if (!hasReading) return Action.NO_READING;
        int startKey = periodKeyOf(contractStartDate);
        if (startKey > 0 && periodKey < startKey) return Action.BEFORE_CONTRACT;
        if (readingTenantId != null && !readingTenantId.isEmpty()
                && !readingTenantId.equals(contractTenantId)) {
            return Action.OTHER_TENANT;
        }
        if (existing == Existing.HAS_PAYMENT) return Action.LOCKED;
        return existing == Existing.UNPAID ? Action.UPDATE : Action.CREATE;
    }
}
