package com.example.manager_room.data.repository;

import android.util.Log;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

public class FirestoreListLiveData<T> extends LiveData<List<T>> {
    private final Query query;
    private final Function<DocumentSnapshot, T> mapper;
    private final Comparator<T> comparator;
    private final MutableLiveData<LoadState> state = new MutableLiveData<>(LoadState.loading());
    private ListenerRegistration registration;

    public FirestoreListLiveData(Query query, Function<DocumentSnapshot, T> mapper, Comparator<T> comparator) {
        this.query = query;
        this.mapper = mapper;
        this.comparator = comparator;
    }

    // Trạng thái tải (đang tải / đã tải / lỗi) để giao diện hiển thị
    public LiveData<LoadState> getState() { return state; }

    // Nghe lại từ đầu (nút "Thử lại")
    public void retry() {
        if (!hasActiveObservers()) return;
        stopListening();
        state.setValue(LoadState.loading());
        startListening();
    }

    @Override
    protected void onActive() {
        startListening();
    }

    @Override
    protected void onInactive() {
        stopListening();
    }

    private void startListening() {
        registration = query.addSnapshotListener((snap, e) -> {
            if (e != null) {
                Log.w("Firestore", "Lỗi lắng nghe danh sách: " + e.getMessage());
                state.setValue(LoadState.error(e));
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
            state.setValue(LoadState.loaded());
        });
    }

    private void stopListening() {
        if (registration != null) {
            registration.remove();
            registration = null;
        }
    }
}
