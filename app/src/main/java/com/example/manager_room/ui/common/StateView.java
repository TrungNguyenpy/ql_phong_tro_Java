package com.example.manager_room.ui.common;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.example.manager_room.R;
import com.example.manager_room.data.repository.LoadState;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.CircularProgressIndicator;

// Khung trạng thái dùng chung: đang tải / rỗng / lỗi. Đặt chồng lên vùng nội dung (FrameLayout)
// và gọi setContentView(vùng nội dung) để tự ẩn/hiện nội dung theo trạng thái.
public class StateView extends FrameLayout {
    private final CircularProgressIndicator progress;
    private final ImageView icon;
    private final TextView title;
    private final TextView message;
    private final MaterialButton action;
    private View content;

    public StateView(@NonNull Context context) {
        this(context, null);
    }

    public StateView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        LayoutInflater.from(context).inflate(R.layout.view_state, this, true);
        progress = findViewById(R.id.stateProgress);
        icon = findViewById(R.id.stateIcon);
        title = findViewById(R.id.stateTitle);
        message = findViewById(R.id.stateMessage);
        action = findViewById(R.id.stateAction);
        setVisibility(GONE);
    }

    public void setContentView(@Nullable View content) {
        this.content = content;
    }

    public void showLoading() {
        progress.setVisibility(VISIBLE);
        icon.setVisibility(GONE);
        title.setVisibility(GONE);
        message.setText(R.string.state_loading);
        action.setVisibility(GONE);
        show();
    }

    public void showEmpty(@StringRes int titleRes, @StringRes int messageRes, @DrawableRes int iconRes) {
        progress.setVisibility(GONE);
        icon.setImageResource(iconRes);
        icon.setVisibility(VISIBLE);
        title.setText(titleRes);
        title.setVisibility(VISIBLE);
        message.setText(messageRes);
        action.setVisibility(GONE);
        show();
    }

    // retry = null hoặc lỗi quyền truy cập thì không hiện nút "Thử lại"
    public void showError(@NonNull LoadState state, @Nullable Runnable retry) {
        progress.setVisibility(GONE);
        icon.setImageResource(R.drawable.ic_alert_triangle);
        icon.setVisibility(VISIBLE);
        title.setText(R.string.state_error_title);
        title.setVisibility(VISIBLE);
        switch (state.errorKind) {
            case NETWORK:
                message.setText(R.string.state_error_network);
                break;
            case PERMISSION:
                message.setText(R.string.state_error_permission);
                break;
            default:
                message.setText(R.string.state_error_generic);
                break;
        }
        boolean canRetry = retry != null && state.errorKind != LoadState.ErrorKind.PERMISSION;
        action.setVisibility(canRetry ? VISIBLE : GONE);
        action.setOnClickListener(canRetry ? v -> retry.run() : null);
        show();
    }

    // Lỗi kèm nội dung thông báo tự chọn (ví dụ lỗi nghiệp vụ không đi qua LoadState); retry = null thì ẩn nút "Thử lại"
    public void showErrorMessage(@NonNull CharSequence text, @Nullable Runnable retry) {
        progress.setVisibility(GONE);
        icon.setImageResource(R.drawable.ic_alert_triangle);
        icon.setVisibility(VISIBLE);
        title.setText(R.string.state_error_title);
        title.setVisibility(VISIBLE);
        message.setText(text);
        action.setVisibility(retry != null ? VISIBLE : GONE);
        action.setOnClickListener(retry != null ? v -> retry.run() : null);
        show();
    }

    public void showContent() {
        setVisibility(GONE);
        if (content != null) content.setVisibility(VISIBLE);
    }

    private void show() {
        setVisibility(VISIBLE);
        if (content != null) content.setVisibility(GONE);
    }
}
