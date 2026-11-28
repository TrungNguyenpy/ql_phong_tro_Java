package com.example.manager_room.data.entity;

import com.google.firebase.firestore.DocumentId;

public class Contract {
    @DocumentId
    private String id;
    private String roomId;
    private String roomNumber;   // bản sao để hiển thị nhanh
    private String tenantId;     // UID Firebase của người thuê
    private String tenantName;   // bản sao để hiển thị nhanh
    private String startDate;    // yyyy-MM-dd
    private String endDate;      // yyyy-MM-dd
    private double rentalPrice;
    private double deposit;
    private String terms;
    private String status;       // "ACTIVE", "EXPIRED", "TERMINATED"
    private String endedAt = "";  // yyyy-MM-dd, ngày trả phòng thực tế (rỗng nếu chưa trả)

    public Contract() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getRoomId() { return roomId; }
    public void setRoomId(String roomId) { this.roomId = roomId; }
    public String getRoomNumber() { return roomNumber; }
    public void setRoomNumber(String roomNumber) { this.roomNumber = roomNumber; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getTenantName() { return tenantName; }
    public void setTenantName(String tenantName) { this.tenantName = tenantName; }
    public String getStartDate() { return startDate; }
    public void setStartDate(String startDate) { this.startDate = startDate; }
    public String getEndDate() { return endDate; }
    public void setEndDate(String endDate) { this.endDate = endDate; }
    public double getRentalPrice() { return rentalPrice; }
    public void setRentalPrice(double rentalPrice) { this.rentalPrice = rentalPrice; }
    public double getDeposit() { return deposit; }
    public void setDeposit(double deposit) { this.deposit = deposit; }
    public String getTerms() { return terms; }
    public void setTerms(String terms) { this.terms = terms; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getEndedAt() { return endedAt; }
    public void setEndedAt(String endedAt) { this.endedAt = endedAt; }
}