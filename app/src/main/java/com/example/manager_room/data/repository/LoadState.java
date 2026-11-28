package com.example.manager_room.data.repository;

import com.google.firebase.firestore.FirebaseFirestoreException;

// Trạng thái tải của một nguồn dữ liệu Firestore (để giao diện hiện đang tải / lỗi)
public final class LoadState {
    public enum Status { LOADING, LOADED, ERROR }

    public enum ErrorKind { NONE, NETWORK, PERMISSION, OTHER }

    public final Status status;
    public final ErrorKind errorKind;

    private LoadState(Status status, ErrorKind errorKind) {
        this.status = status;
        this.errorKind = errorKind;
    }

    public static LoadState loading() { return new LoadState(Status.LOADING, ErrorKind.NONE); }

    public static LoadState loaded() { return new LoadState(Status.LOADED, ErrorKind.NONE); }

    public static LoadState error(Exception e) {
        ErrorKind kind = ErrorKind.OTHER;
        if (e instanceof FirebaseFirestoreException) {
            switch (((FirebaseFirestoreException) e).getCode()) {
                case UNAVAILABLE:
                case DEADLINE_EXCEEDED:
                    kind = ErrorKind.NETWORK;
                    break;
                case PERMISSION_DENIED:
                case UNAUTHENTICATED:
                    kind = ErrorKind.PERMISSION;
                    break;
                default:
                    break;
            }
        }
        return new LoadState(Status.ERROR, kind);
    }
}
