package com.example.manager_room.data.entity;

import com.google.firebase.firestore.DocumentId;

/**
 * Sự cố / yêu cầu sửa chữa (Phần 6C). Tài liệu issues/{id}.
 * Mọi trường đều có giá trị mặc định. KHÔNG thêm getter kiểu isXxx() vào lớp này (Firestore sẽ ghi thêm
 * trường khi add/set); các phép kiểm tra nằm ở IssueLogic.
 */
public class Issue {
    // category
    public static final String CAT_ELECTRIC = "ELECTRIC";
    public static final String CAT_WATER = "WATER";
    public static final String CAT_DEVICE = "DEVICE";
    public static final String CAT_SECURITY = "SECURITY";
    public static final String CAT_OTHER = "OTHER";
    // urgency
    public static final String URGENCY_NORMAL = "NORMAL";
    public static final String URGENCY_URGENT = "URGENT";
    // status
    public static final String STATUS_OPEN = "OPEN";
    public static final String STATUS_IN_PROGRESS = "IN_PROGRESS";
    public static final String STATUS_DONE = "DONE";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_CANCELLED = "CANCELLED";

    @DocumentId
    private String id;
    private String roomId = "";
    private String roomNumber = "";   // bản sao để hiển thị (chủ trọ đổi số phòng thì được đồng bộ)
    private String tenantId = "";
    private String tenantName = "";   // chỉ để hiển thị, Rules không kiểm
    private String contractId = "";
    private String title = "";        // tối đa 80 ký tự
    private String description = "";  // tối đa 500 ký tự
    private String category = CAT_OTHER;
    private String urgency = URGENCY_NORMAL;
    private String status = STATUS_OPEN;
    private String adminNote = "";    // phản hồi của chủ trọ, tối đa 500 ký tự
    private String createdAt = "";    // "yyyy-MM-dd HH:mm"
    private String updatedAt = "";    // "yyyy-MM-dd HH:mm"
    private String resolvedAt = "";   // "" cho tới khi DONE hoặc REJECTED

    public Issue() { }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getRoomId() { return roomId; }
    public void setRoomId(String v) { this.roomId = v == null ? "" : v; }
    public String getRoomNumber() { return roomNumber; }
    public void setRoomNumber(String v) { this.roomNumber = v == null ? "" : v; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String v) { this.tenantId = v == null ? "" : v; }
    public String getTenantName() { return tenantName; }
    public void setTenantName(String v) { this.tenantName = v == null ? "" : v; }
    public String getContractId() { return contractId; }
    public void setContractId(String v) { this.contractId = v == null ? "" : v; }
    public String getTitle() { return title; }
    public void setTitle(String v) { this.title = v == null ? "" : v; }
    public String getDescription() { return description; }
    public void setDescription(String v) { this.description = v == null ? "" : v; }
    public String getCategory() { return category; }
    public void setCategory(String v) { this.category = v == null ? CAT_OTHER : v; }
    public String getUrgency() { return urgency; }
    public void setUrgency(String v) { this.urgency = v == null ? URGENCY_NORMAL : v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { this.status = v == null ? STATUS_OPEN : v; }
    public String getAdminNote() { return adminNote; }
    public void setAdminNote(String v) { this.adminNote = v == null ? "" : v; }
    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String v) { this.createdAt = v == null ? "" : v; }
    public String getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(String v) { this.updatedAt = v == null ? "" : v; }
    public String getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(String v) { this.resolvedAt = v == null ? "" : v; }
}
