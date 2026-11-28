package com.example.manager_room.data.repository;

import androidx.lifecycle.LiveData;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;

import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

public class FirestoreListLiveData<T> extends LiveData<List<T>> {
    private final Query query;
    private final Function<DocumentSnapshot, T> mapper;
    private final Comparator<T> comparator;
    private ListenerRegistration registration;

    public FirestoreListLiveData(Query query, Function<DocumentSnapshot, T> mapper, Comparator<T> comparator) {
        this.query = query;
        this.mapper = mapper;
        this.comparator = comparator;
    }

    @Override
    protected void onActive() {
        registration = query.addSnapshotListener((snap, e) -> {
            if (e != null) {
                Log.w("Firestore", "Lỗi lắng nghe danh sách: " + e.getMessage());
                return;
            }
            if (snap == null) return;
            List<T> list = new ArrayList<>();
            for (DocumentSnapshot d : snap.getDocuments()) {
                T item = mapper.apply(d);
                if (item != null) list.add(item);
            }
            if (comparator != null) Collections.sort(list, comparator);
            setValue(list);
        });
    }

    @Override
    protected void onInactive() {
        if (registration != null) {
            registration.remove();
            registration = null;
        }
    }
}