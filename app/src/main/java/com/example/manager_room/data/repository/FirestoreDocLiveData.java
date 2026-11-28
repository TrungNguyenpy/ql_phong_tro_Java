package com.example.manager_room.data.repository;

import androidx.lifecycle.LiveData;

import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.function.Function;

public class FirestoreDocLiveData<T> extends LiveData<T> {
    private final DocumentReference ref;
    private final Function<DocumentSnapshot, T> mapper;
    private ListenerRegistration registration;

    public FirestoreDocLiveData(DocumentReference ref, Function<DocumentSnapshot, T> mapper) {
        this.ref = ref;
        this.mapper = mapper;
    }

    @Override
    protected void onActive() {
        registration = ref.addSnapshotListener((doc, e) -> {
            if (e != null || doc == null) return;
            setValue(doc.exists() ? mapper.apply(doc) : null);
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