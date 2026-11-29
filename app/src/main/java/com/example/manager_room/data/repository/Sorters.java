package com.example.manager_room.data.repository;

import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.data.entity.Issue;
import com.example.manager_room.data.entity.MeterReading;
import com.example.manager_room.data.entity.RentalRoom;

import java.util.Comparator;

public class Sorters {
    public static final Comparator<RentalRoom> ROOMS_BY_NUMBER = (a, b) ->
            String.valueOf(a.getRoomNumber()).compareToIgnoreCase(String.valueOf(b.getRoomNumber()));

    // Mới nhất trước
    public static final Comparator<Invoice> INVOICES_NEWEST_FIRST = (a, b) -> {
        int cmp = Integer.compare(b.getYear() * 100 + b.getMonth(), a.getYear() * 100 + a.getMonth());
        if (cmp != 0) return cmp;
        return String.valueOf(b.getCreatedDate()).compareTo(String.valueOf(a.getCreatedDate()));
    };

    public static final Comparator<MeterReading> READINGS_NEWEST_FIRST = (a, b) ->
            Integer.compare(b.getYear() * 100 + b.getMonth(), a.getYear() * 100 + a.getMonth());

    // Sự cố: gửi mới nhất trước (createdAt dạng yyyy-MM-dd HH:mm so sánh chuỗi được)
    public static final Comparator<Issue> ISSUES_NEWEST_FIRST = (a, b) ->
            String.valueOf(b.getCreatedAt()).compareTo(String.valueOf(a.getCreatedAt()));

    // Ngày bắt đầu mới nhất trước
    public static final Comparator<Contract> CONTRACTS_NEWEST_FIRST = (a, b) ->
            String.valueOf(b.getStartDate()).compareTo(String.valueOf(a.getStartDate()));
}
