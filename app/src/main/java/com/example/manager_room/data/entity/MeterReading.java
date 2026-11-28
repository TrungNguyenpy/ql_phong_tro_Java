package com.example.manager_room.data.entity;

import com.google.firebase.firestore.DocumentId;

public class MeterReading {
    @DocumentId
    private String id;
    private String roomId;
    private String tenantId;   // người thuê lúc nhập số liệu ("" nếu phòng chưa có hợp đồng)
    private int month;
    private int year;
    private int oldElectricity;
    private int newElectricity;
    private int oldWater;
    private int newWater;

    public MeterReading() { }

    public MeterReading(String roomId, String tenantId, int month, int year,
                        int oldElectricity, int newElectricity, int oldWater, int newWater) {
        this.roomId = roomId;
        this.tenantId = tenantId;
        this.month = month;
        this.year = year;
        this.oldElectricity = oldElectricity;
        this.newElectricity = newElectricity;
        this.oldWater = oldWater;
        this.newWater = newWater;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getRoomId() { return roomId; }
    public void setRoomId(String roomId) { this.roomId = roomId; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public int getMonth() { return month; }
    public void setMonth(int month) { this.month = month; }
    public int getYear() { return year; }
    public void setYear(int year) { this.year = year; }
    public int getOldElectricity() { return oldElectricity; }
    public void setOldElectricity(int v) { this.oldElectricity = v; }
    public int getNewElectricity() { return newElectricity; }
    public void setNewElectricity(int v) { this.newElectricity = v; }
    public int getOldWater() { return oldWater; }
    public void setOldWater(int v) { this.oldWater = v; }
    public int getNewWater() { return newWater; }
    public void setNewWater(int v) { this.newWater = v; }
}