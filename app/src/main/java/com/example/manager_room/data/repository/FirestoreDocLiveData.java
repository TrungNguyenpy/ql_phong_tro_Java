package com.example.manager_room.data.repository;

import android.util.Log;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.function.Function;

public class FirestoreDocLiveData<T> extends LiveData<T> {
    private final DocumentReference ref;
    private final Function<DocumentSnapshot, T> mapper;
    private final MutableLiveData<LoadState> state = new MutableLiveData<>(LoadState.loading());
    private ListenerRegistration registration;

    public FirestoreDocLiveData(DocumentReference ref, Function<DocumentSnapshot, T> mapper) {
        this.ref = ref;
        this.mapper = mapper;
    }

    public LiveData<LoadState> getState() { return state; }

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
        registration = ref.addSnapshotListener((doc, e) -> {
            if (e != null) {
                Log.w("Firestore", "Lỗi lắng nghe tài liệu: " + e.getMessage());
                state.setValue(LoadState.error(e));
                return;
            }
            if (doc == null) return;
            setValue(doc.exists() ? mapper.apply(doc) : null);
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
