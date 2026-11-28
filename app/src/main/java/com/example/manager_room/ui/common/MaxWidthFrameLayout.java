package com.example.manager_room.ui.common;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.manager_room.R;

// FrameLayout giới hạn chiều rộng nội dung (máy tính bảng); đặt layout_gravity="center_horizontal" để căn giữa
public class MaxWidthFrameLayout extends FrameLayout {
    private int maxWidthPx = 0;

    public MaxWidthFrameLayout(@NonNull Context context) {
        this(context, null);
    }

    public MaxWidthFrameLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        if (attrs != null) {
            TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.MaxWidthFrameLayout);
            maxWidthPx = a.getDimensionPixelSize(R.styleable.MaxWidthFrameLayout_contentMaxWidth, 0);
            a.recycle();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (maxWidthPx > 0) {
            int mode = View.MeasureSpec.getMode(widthMeasureSpec);
            int size = View.MeasureSpec.getSize(widthMeasureSpec);
            if (mode != View.MeasureSpec.UNSPECIFIED && size > maxWidthPx) {
                widthMeasureSpec = View.MeasureSpec.makeMeasureSpec(maxWidthPx, mode);
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }
}
