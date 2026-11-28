package com.example.manager_room.data.entity;

import com.google.firebase.firestore.DocumentId;

public class RentalRoom {
    @DocumentId
    private String id;
    private String roomNumber;
    private double price;
    private double area;
    private String status;     // "AVAILABLE", "RENTED", "MAINTENANCE"
    private String imagePath;

    public RentalRoom() { }

    public RentalRoom(String roomNumber, double price, double area, String status, String imagePath) {
        this.roomNumber = roomNumber;
        this.price = price;
        this.area = area;
        this.status = status;
        this.imagePath = imagePath;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getRoomNumber() { return roomNumber; }
    public void setRoomNumber(String roomNumber) { this.roomNumber = roomNumber; }
    public double getPrice() { return price; }
    public void setPrice(double price) { this.price = price; }
    public double getArea() { return area; }
    public void setArea(double area) { this.area = area; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getImagePath() { return imagePath; }
    public void setImagePath(String imagePath) { this.imagePath = imagePath; }
}