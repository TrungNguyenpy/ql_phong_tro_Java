package com.example.manager_room.ui.admin;

import androidx.lifecycle.ViewModel;

// Bộ lọc tạm khi chuyển tab từ màn Tổng quan (setSelectedItemId không mang tham số).
// ViewModel gắn với AdminMainActivity; màn đích đọc xong phải gọi consume để xóa (-1 = không có).
public class AdminNavState extends ViewModel {
    private int invoiceTab = -1;   // 0 Tất cả, 1 Chưa thu, 2 Đã thu
    private int roomTab = -1;      // 0 Tất cả, 1 Đang thuê, 2 Trống

    private String invoiceRoomId = "";   // lọc hóa đơn theo phòng khi đi từ Chi tiết phòng ("" = không có)
    private String meterRoomId = "";     // chọn sẵn phòng ở màn Điện nước

    private String issueStatus = "";   // lọc sự cố theo trạng thái khi đi từ Tổng quan ("" = không có, "ALL" = tất cả)
    private String issueRoomId = "";   // lọc sự cố theo phòng ("" = không có)

    public void requestIssueStatus(String status) { issueStatus = status == null ? "" : status; }

    public void requestIssueRoom(String roomId) { issueRoomId = roomId == null ? "" : roomId; }

    public String consumeIssueStatus() {
        String s = issueStatus;
        issueStatus = "";
        return s;
    }

    public String consumeIssueRoom() {
        String r = issueRoomId;
        issueRoomId = "";
        return r;
    }

    public void requestInvoiceTab(int tab) { invoiceTab = tab; }

    public void requestInvoiceRoom(String roomId) { invoiceRoomId = roomId == null ? "" : roomId; }

    public void requestMeterRoom(String roomId) { meterRoomId = roomId == null ? "" : roomId; }

    public String consumeInvoiceRoom() {
        String r = invoiceRoomId;
        invoiceRoomId = "";
        return r;
    }

    public String consumeMeterRoom() {
        String r = meterRoomId;
        meterRoomId = "";
        return r;
    }

    public void requestRoomTab(int tab) { roomTab = tab; }

    public int consumeInvoiceTab() {
        int t = invoiceTab;
        invoiceTab = -1;
        return t;
    }

    public int consumeRoomTab() {
        int t = roomTab;
        roomTab = -1;
        return t;
    }
}
