package com.example.manager_room.data.entity;

import com.google.firebase.firestore.DocumentId;

public class Invoice {
    @DocumentId
    private String id;
    private String contractId;
    private String roomId;
    private String roomNumber;     // bản sao để hiển thị nhanh
    private String tenantId;
    private String tenantName;
    private String meterReadingId;
    private int month;
    private int year;
    private double roomAmount;
    private double electricityAmount;
    private double waterAmount;
    private double serviceAmount;
    private double totalAmount;
    private boolean paid;          // true: ĐÃ THU ĐỦ (trường Firestore tên "paid")
    private String createdDate;
    // Phần 5A (đều có mặc định để hóa đơn cũ không hỏng; hóa đơn cũ chỉ có paid=true vẫn là đã thu đủ)
    private double paidAmount;     // số đã thu cộng dồn (đồng), 0 nếu chưa thu
    private String paidAt = "";    // ngày thu gần nhất "yyyy-MM-dd", "" nếu chưa/không rõ
    private String payMethod = ""; // "CASH" | "TRANSFER" | "DEPOSIT" (trừ cọc khi trả phòng) | ""
    // Phần 6A: người thuê báo "Tôi đã chuyển khoản" (chỉ là thông báo, KHÔNG làm hóa đơn thành đã thu).
    // Mặc định "" để hóa đơn cũ không hỏng. KHÔNG thêm getter kiểu isXxx() vào lớp này (Firestore sẽ
    // ghi thêm trường khi add/set); phép kiểm tra nằm ở InvoiceCalculator.
    private String transferReportedAt = ""; // "yyyy-MM-dd HH:mm" lúc báo, "" nếu chưa báo
    private String transferNote = "";       // ghi chú của người thuê (tối đa 200 ký tự), "" nếu không có

    public Invoice() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getContractId() { return contractId; }
    public void setContractId(String v) { this.contractId = v; }
    public String getRoomId() { return roomId; }
    public void setRoomId(String v) { this.roomId = v; }
    public String getRoomNumber() { return roomNumber; }
    public void setRoomNumber(String v) { this.roomNumber = v; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String v) { this.tenantId = v; }
    public String getTenantName() { return tenantName; }
    public void setTenantName(String v) { this.tenantName = v; }
    public String getMeterReadingId() { return meterReadingId; }
    public void setMeterReadingId(String v) { this.meterReadingId = v; }
    public int getMonth() { return month; }
    public void setMonth(int v) { this.month = v; }
    public int getYear() { return year; }
    public void setYear(int v) { this.year = v; }
    public double getRoomAmount() { return roomAmount; }
    public void setRoomAmount(double v) { this.roomAmount = v; }
    public double getElectricityAmount() { return electricityAmount; }
    public void setElectricityAmount(double v) { this.electricityAmount = v; }
    public double getWaterAmount() { return waterAmount; }
    public void setWaterAmount(double v) { this.waterAmount = v; }
    public double getServiceAmount() { return serviceAmount; }
    public void setServiceAmount(double v) { this.serviceAmount = v; }
    public double getTotalAmount() { return totalAmount; }
    public void setTotalAmount(double v) { this.totalAmount = v; }
    public boolean isPaid() { return paid; }
    public void setPaid(boolean paid) { this.paid = paid; }
    public String getCreatedDate() { return createdDate; }
    public void setCreatedDate(String v) { this.createdDate = v; }
    public double getPaidAmount() { return paidAmount; }
    public void setPaidAmount(double v) { this.paidAmount = v; }
    public String getPaidAt() { return paidAt; }
    public void setPaidAt(String v) { this.paidAt = v == null ? "" : v; }
    public String getPayMethod() { return payMethod; }
    public void setPayMethod(String v) { this.payMethod = v == null ? "" : v; }
    public String getTransferReportedAt() { return transferReportedAt; }
    public void setTransferReportedAt(String v) { this.transferReportedAt = v == null ? "" : v; }
    public String getTransferNote() { return transferNote; }
    public void setTransferNote(String v) { this.transferNote = v == null ? "" : v; }
}
