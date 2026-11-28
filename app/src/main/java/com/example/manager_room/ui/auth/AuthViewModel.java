package com.example.manager_room.ui.auth;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.manager_room.data.model.UserProfile;
import com.example.manager_room.data.repository.UserRepository;

public class AuthViewModel extends AndroidViewModel {
    private final UserRepository userRepository;
    private final MutableLiveData<UserProfile> authSuccessState = new MutableLiveData<>();
    private final MutableLiveData<String> errorMessageState = new MutableLiveData<>();
    private final MutableLiveData<String> infoMessageState = new MutableLiveData<>();

    public AuthViewModel(@NonNull Application application) {
        super(application);
        userRepository = new UserRepository(application);
    }

    public LiveData<UserProfile> getAuthSuccessState() { return authSuccessState; }
    public LiveData<String> getErrorMessageState() { return errorMessageState; }
    public LiveData<String> getInfoMessageState() { return infoMessageState; }

    private final UserRepository.AuthCallback authCallback = new UserRepository.AuthCallback() {
        @Override
        public void onSuccess(UserProfile user) {
            authSuccessState.postValue(user);
        }

        @Override
        public void onError(String message) {
            errorMessageState.postValue(message);
        }
    };

    public void login(String email, String password) {
        if (email.isEmpty() || password.isEmpty()) {
            errorMessageState.setValue("Vui lòng nhập đầy đủ thông tin!");
            return;
        }
        userRepository.login(email, password, authCallback);
    }

    public void register(String email, String password, String fullName, String phone) {
        if (email.isEmpty() || password.isEmpty() || fullName.isEmpty() || phone.isEmpty()) {
            errorMessageState.setValue("Vui lòng nhập đầy đủ thông tin!");
            return;
        }
        userRepository.register(email, password, fullName, phone, authCallback);
    }

    public void resetPassword(String email) {
        if (email.isEmpty()) {
            errorMessageState.setValue("Vui lòng nhập email!");
            return;
        }
        userRepository.sendPasswordReset(email, new UserRepository.ResultCallback() {
            @Override
            public void onSuccess() {
                infoMessageState.postValue("Nếu email đã đăng ký, bạn sẽ nhận được thư đặt lại mật khẩu (kiểm tra cả mục Spam).");
            }

            @Override
            public void onError(String message) {
                errorMessageState.postValue(message);
            }
        });
    }
}