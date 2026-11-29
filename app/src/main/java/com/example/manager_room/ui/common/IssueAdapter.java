package com.example.manager_room.ui.common;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Issue;
import com.example.manager_room.databinding.ItemIssueBinding;

import java.util.Objects;

/** Danh sách sự cố; showTenant = true khi chủ trọ dùng (6C-2) để hiện tên người thuê. */
public class IssueAdapter extends ListAdapter<Issue, IssueAdapter.Holder> {

    public interface OnIssueClickListener {
        void onIssueClick(Issue issue);
    }

    private final OnIssueClickListener listener;
    private final boolean showTenant;

    public IssueAdapter(OnIssueClickListener listener, boolean showTenant) {
        super(DIFF);
        this.listener = listener;
        this.showTenant = showTenant;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(ItemIssueBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        Issue issue = getItem(position);
        ItemIssueBinding b = h.binding;
        b.tvIssueTitle.setText(issue.getTitle());
        IssueUi.bindStatusBadge(b.getRoot().getContext(), b.tvIssueStatus, issue.getStatus());

        String meta = b.getRoot().getContext().getString(R.string.issue_meta,
                b.getRoot().getContext().getString(IssueUi.categoryRes(issue.getCategory())),
                issue.getRoomNumber() == null || issue.getRoomNumber().isEmpty() ? "-" : issue.getRoomNumber(),
                IssueUi.time(issue.getCreatedAt()));
        if (showTenant && !issue.getTenantName().isEmpty()) {
            meta = issue.getTenantName() + " · " + meta;
        }
        b.tvIssueMeta.setText(meta);
        b.tvIssueUrgent.setVisibility(Issue.URGENCY_URGENT.equals(issue.getUrgency()) ? View.VISIBLE : View.GONE);

        String note = issue.getAdminNote();
        if (note == null || note.isEmpty()) {
            b.tvIssueReply.setVisibility(View.GONE);
        } else {
            b.tvIssueReply.setVisibility(View.VISIBLE);
            b.tvIssueReply.setText(b.getRoot().getContext().getString(R.string.issue_reply_preview, note));
        }
        b.cardIssue.setOnClickListener(v -> listener.onIssueClick(issue));
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ItemIssueBinding binding;

        Holder(ItemIssueBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }

    private static final DiffUtil.ItemCallback<Issue> DIFF = new DiffUtil.ItemCallback<Issue>() {
        @Override
        public boolean areItemsTheSame(@NonNull Issue a, @NonNull Issue b) {
            return Objects.equals(a.getId(), b.getId());
        }

        @Override
        public boolean areContentsTheSame(@NonNull Issue a, @NonNull Issue b) {
            return a.getStatus().equals(b.getStatus()) && a.getAdminNote().equals(b.getAdminNote())
                    && a.getUpdatedAt().equals(b.getUpdatedAt()) && a.getTitle().equals(b.getTitle())
                    && a.getRoomNumber().equals(b.getRoomNumber()) && a.getTenantName().equals(b.getTenantName())
                    && a.getUrgency().equals(b.getUrgency()) && a.getCategory().equals(b.getCategory());
        }
    };
}
