package com.example.manager_room.ui.admin;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.model.UserProfile;
import com.example.manager_room.databinding.ItemTenantBinding;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

public class TenantAdapter extends ListAdapter<TenantAdapter.Row, TenantAdapter.VH> {

    // Một dòng = người thuê + hợp đồng ACTIVE của họ (null nếu chưa thuê)
    public static class Row {
        public final UserProfile user;
        public final Contract active;

        public Row(UserProfile user, Contract active) {
            this.user = user;
            this.active = active;
        }
    }

    public interface OnTenantClickListener {
        void onTenantClick(UserProfile user);
    }

    private final OnTenantClickListener listener;

    public TenantAdapter(OnTenantClickListener listener) {
        super(DIFF);
        this.listener = listener;
    }

    private static String s(String v) {
        return v == null ? "" : v;
    }

    private static final DiffUtil.ItemCallback<Row> DIFF = new DiffUtil.ItemCallback<Row>() {
        @Override
        public boolean areItemsTheSame(@NonNull Row a, @NonNull Row b) {
            return a.user.getUid().equals(b.user.getUid());
        }

        @Override
        public boolean areContentsTheSame(@NonNull Row a, @NonNull Row b) {
            return a.user.getFullName().equals(b.user.getFullName())
                    && a.user.getPhone().equals(b.user.getPhone())
                    && (a.active == null) == (b.active == null)
                    && (a.active == null
                    || (s(a.active.getRoomNumber()).equals(s(b.active.getRoomNumber()))
                    && s(a.active.getEndDate()).equals(s(b.active.getEndDate()))));
        }
    };

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(ItemTenantBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        holder.bind(getItem(position), listener);
    }

    static class VH extends RecyclerView.ViewHolder {
        private final ItemTenantBinding b;

        VH(ItemTenantBinding binding) {
            super(binding.getRoot());
            this.b = binding;
        }

        void bind(Row row, OnTenantClickListener listener) {
            Context ctx = itemView.getContext();
            UserProfile u = row.user;
            String name = u.getFullName().isEmpty() ? ctx.getString(R.string.tn_no_name) : u.getFullName();
            String phone = u.getPhone().isEmpty() ? ctx.getString(R.string.tn_no_phone) : u.getPhone();

            b.tvTenantAvatar.setText(name.substring(0, 1).toUpperCase());
            b.tvTenantName.setText(name);
            b.tvTenantPhone.setText(phone);

            boolean renting = row.active != null;
            int colorRes = renting ? R.color.status_green : R.color.text_secondary;
            int bgRes = renting ? R.color.status_green_bg : R.color.tonal_btn_bg;
            String badge = renting
                    ? ctx.getString(R.string.tn_badge_room, s(row.active.getRoomNumber()))
                    : ctx.getString(R.string.tn_badge_idle);
            b.tvTenantBadge.setText(badge);
            b.tvTenantBadge.setTextColor(ContextCompat.getColor(ctx, colorRes));
            b.tvTenantBadge.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(ctx, bgRes)));

            String extra = renting ? expiryText(ctx, row.active.getEndDate()) : "";
            b.tvTenantExtra.setText(extra);
            b.tvTenantExtra.setVisibility(extra.isEmpty() ? View.GONE : View.VISIBLE);

            itemView.setContentDescription(ctx.getString(R.string.tn_item_cd, name, badge));
            itemView.setOnClickListener(v -> {
                if (listener != null) listener.onTenantClick(u);
            });
        }

        // "Quá hạn n ngày" / "Còn n ngày" (trong 30 ngày) / "Hết hạn dd/MM/yyyy"
        private static String expiryText(Context ctx, String endIso) {
            if (endIso == null || endIso.isEmpty()) return "";
            try {
                Date end = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(endIso);
                if (end == null) return "";
                long days = TimeUnit.MILLISECONDS.toDays(end.getTime() - System.currentTimeMillis());
                if (days < 0) return ctx.getString(R.string.tn_expired_days, (int) -days);
                if (days <= 30) return ctx.getString(R.string.tn_expiring_days, (int) days);
                return ctx.getString(R.string.tn_expires, ContractHistoryBinder.formatDate(endIso));
            } catch (Exception e) {
                return "";
            }
        }
    }
}
