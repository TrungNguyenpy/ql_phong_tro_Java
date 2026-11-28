package com.example.manager_room.data.model;

import com.google.firebase.firestore.DocumentSnapshot;

public class UserProfile {
    private final String uid, email, fullName, phone, role, identityCard, address;

    public UserProfile(String uid, String email, String fullName, String phone,
                       String role, String identityCard, String address) {
        this.uid = uid;
        this.email = email;
        this.fullName = fullName;
        this.phone = phone;
        this.role = role;
        this.identityCard = identityCard;
        this.address = address;
    }

    public static UserProfile fromDoc(DocumentSnapshot doc) {
        String role = doc.getString("role");
        return new UserProfile(doc.getId(),
                s(doc.getString("email")), s(doc.getString("fullName")), s(doc.getString("phone")),
                role == null || role.isEmpty() ? "USER" : role,
                s(doc.getString("identityCard")), s(doc.getString("address")));
    }

    private static String s(String v) {
        return v == null ? "" : v;
    }

    public String getUid() { return uid; }
    public String getEmail() { return email; }
    public String getFullName() { return fullName; }
    public String getPhone() { return phone; }
    public String getRole() { return role; }
    public String getIdentityCard() { return identityCard; }
    public String getAddress() { return address; }
}