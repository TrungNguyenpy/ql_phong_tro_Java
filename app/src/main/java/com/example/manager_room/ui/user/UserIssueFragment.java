package com.example.manager_room.ui.user;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Issue;
import com.example.manager_room.data.repository.LoadState;
import com.example.manager_room.databinding.DialogIssueDetailBinding;
import com.example.manager_room.databinding.DialogIssueFormBinding;
import com.example.manager_room.databinding.FragmentIssueListBinding;
import com.example.manager_room.ui.common.IssueAdapter;
import com.example.manager_room.ui.common.IssueUi;
import com.example.manager_room.util.DialogUtils;
import com.example.manager_room.util.IssueLogic;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.tabs.TabLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * Báo sự cố / yêu cầu sửa chữa của người thuê (Phần 6C-1). Không phải tab: mở từ thẻ "Báo sự cố" ở trang
 * chính. Xem danh sách theo trạng thái, xem chi tiết kèm phản hồi của chủ trọ, hủy khi còn "Mới", gửi sự
 * cố mới (chỉ khi có hợp đồng đang hiệu lực: Rules kiểm lại). Dùng UserViewModel chung theo Activity.
 */
public class UserIssueFragment extends Fragment {
    private FragmentIssueListBinding binding;
    private UserViewModel userViewModel;
    private IssueAdapter adapter;
    private boolean loaded = false;
    private List<Issue> all = new ArrayList<>();
    private IssueLogic.TenantFilter filter = IssueLogic.TenantFilter.ALL;
    private AlertDialog detailDialog;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentIssueListBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        userViewModel = UserViewModel.of(this);

        adapter = new IssueAdapter(this::showDetail, false);
        binding.rvIssues.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvIssues.setAdapter(adapter);
        binding.stateIssues.setContentView(binding.rvIssues);
        binding.stateIssues.showLoading();

        userViewModel.getMyIssuesState().observe(getViewLifecycleOwner(), st -> {
            if (binding == null || loaded || st == null) return;
            if (st.status == LoadState.Status.LOADING) {
                binding.stateIssues.showLoading();
            } else if (st.status == LoadState.Status.ERROR) {
                // lỗi mạng hoặc bị từ chối quyền: StateView hiện đúng thông báo, có nút thử lại
                binding.stateIssues.showError(st, userViewModel::retryMyIssues);
            }
        });

        userViewModel.getMyIssues().observe(getViewLifecycleOwner(), list -> {
            if (binding == null || list == null) return;
            loaded = true;
            all = list;
            applyFilter();
            refreshDetail();
        });

        binding.tabIssues.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                filter = tab.getPosition() == 1 ? IssueLogic.TenantFilter.OPEN
                        : tab.getPosition() == 2 ? IssueLogic.TenantFilter.CLOSED : IssueLogic.TenantFilter.ALL;
                applyFilter();
            }

            @Override public void onTabUnselected(TabLayout.Tab tab) { }
            @Override public void onTabReselected(TabLayout.Tab tab) { }
        });

        binding.btnNewIssue.setOnClickListener(v -> {
            String blocked = userViewModel.checkCanSubmitIssue();
            if (blocked != null) {
                Toast.makeText(requireContext(), blocked, Toast.LENGTH_LONG).show();
                return;
            }
            showForm();
        });
    }

    private void applyFilter() {
        if (binding == null || !loaded) return;
        List<Issue> result = IssueLogic.filterForTenant(all, filter);
        adapter.submitList(result);
        if (all.isEmpty()) {
            binding.stateIssues.showEmpty(R.string.issue_empty_title, R.string.issue_empty_msg,
                    R.drawable.ic_alert_triangle);
        } else if (result.isEmpty()) {
            binding.stateIssues.showEmpty(R.string.issue_filter_empty_title, R.string.issue_filter_empty_msg,
                    R.drawable.ic_alert_triangle);
        } else {
            binding.stateIssues.showContent();
        }
    }

    // ---------- Form gửi sự cố ----------
    private void showForm() {
        DialogIssueFormBinding d = DialogIssueFormBinding.inflate(LayoutInflater.from(requireContext()));
        AlertDialog dialog = DialogUtils.showForm(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.issue_form_title)
                .setView(d.getRoot())
                .setPositiveButton(R.string.issue_form_send, null)
                .setNegativeButton(R.string.action_cancel, null));
        // Ghi đè để kiểm tra mà không tự đóng hộp thoại khi sai
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String title = IssueLogic.normalize(d.etIssueTitle.getText() == null ? "" : d.etIssueTitle.getText().toString());
            String desc = IssueLogic.normalize(d.etIssueDesc.getText() == null ? "" : d.etIssueDesc.getText().toString());
            String category = categoryOf(d.rgIssueCategory.getCheckedRadioButtonId());
            String urgency = d.cbIssueUrgent.isChecked() ? Issue.URGENCY_URGENT : Issue.URGENCY_NORMAL;

            d.tilIssueTitle.setError(null);
            d.tilIssueDesc.setError(null);
            IssueLogic.FormError err = IssueLogic.validateForm(title, desc, category, urgency);
            if (err == IssueLogic.FormError.TITLE_EMPTY) {
                d.tilIssueTitle.setError(getString(R.string.issue_err_title_empty));
                return;
            } else if (err == IssueLogic.FormError.TITLE_TOO_LONG) {
                d.tilIssueTitle.setError(getString(R.string.issue_err_title_long, IssueLogic.TITLE_MAX));
                return;
            } else if (err == IssueLogic.FormError.DESC_EMPTY) {
                d.tilIssueDesc.setError(getString(R.string.issue_err_desc_empty));
                return;
            } else if (err == IssueLogic.FormError.DESC_TOO_LONG) {
                d.tilIssueDesc.setError(getString(R.string.issue_err_desc_long, IssueLogic.DESCRIPTION_MAX));
                return;
            } else if (err != IssueLogic.FormError.NONE) {
                Toast.makeText(requireContext(), R.string.issue_err_generic, Toast.LENGTH_LONG).show();
                return;
            }

            // Khóa nút trong lúc gửi để không gửi hai lần
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
            userViewModel.submitIssue(title, desc, category, urgency, new UserViewModel.UpdateCallback() {
                @Override
                public void onSuccess() {
                    if (dialog.isShowing()) dialog.dismiss();
                    if (binding != null) {
                        Toast.makeText(requireContext(), R.string.issue_sent_ok, Toast.LENGTH_SHORT).show();
                    }
                }

                @Override
                public void onError(String error) {
                    if (!dialog.isShowing()) return;
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);
                    Toast.makeText(dialog.getContext(), error, Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private String categoryOf(int checkedId) {
        if (checkedId == R.id.rbCatElectric) return Issue.CAT_ELECTRIC;
        if (checkedId == R.id.rbCatWater) return Issue.CAT_WATER;
        if (checkedId == R.id.rbCatDevice) return Issue.CAT_DEVICE;
        if (checkedId == R.id.rbCatSecurity) return Issue.CAT_SECURITY;
        return Issue.CAT_OTHER;
    }

    // ---------- Chi tiết ----------
    private String shownIssueId;
    private DialogIssueDetailBinding detailBinding;

    private void showDetail(Issue issue) {
        shownIssueId = issue.getId();
        detailBinding = DialogIssueDetailBinding.inflate(LayoutInflater.from(requireContext()));
        bindDetail(issue);
        MaterialAlertDialogBuilder b = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(issue.getTitle())
                .setView(detailBinding.getRoot())
                .setPositiveButton(R.string.xfer_close, null);
        if (IssueLogic.canTenantCancel(issue)) {
            b.setNegativeButton(R.string.issue_btn_cancel, (dlg, w) -> confirmCancel(issue));
        }
        detailDialog = b.show();
        detailDialog.setOnDismissListener(dlg -> {
            detailDialog = null;
            detailBinding = null;
            shownIssueId = null;
        });
    }

    // Chủ trọ đổi trạng thái hoặc phản hồi khi hộp thoại đang mở: cập nhật nội dung theo dữ liệu mới
    private void refreshDetail() {
        if (detailDialog == null || detailBinding == null || shownIssueId == null) return;
        for (Issue i : all) {
            if (shownIssueId.equals(i.getId())) {
                bindDetail(i);
                if (!IssueLogic.canTenantCancel(i)) {
                    android.widget.Button neg = detailDialog.getButton(AlertDialog.BUTTON_NEGATIVE);
                    if (neg != null) neg.setVisibility(View.GONE);
                }
                return;
            }
        }
        detailDialog.dismiss();   // sự cố đã bị xóa
    }

    private void bindDetail(Issue issue) {
        IssueUi.bindStatusBadge(requireContext(), detailBinding.tvDetailStatus, issue.getStatus());
        String room = issue.getRoomNumber().isEmpty() ? "-" : issue.getRoomNumber();
        detailBinding.tvDetailMeta.setText(getString(R.string.issue_detail_meta,
                getString(IssueUi.categoryRes(issue.getCategory())), room,
                getString(Issue.URGENCY_URGENT.equals(issue.getUrgency()) ? R.string.issue_urgency_urgent : R.string.issue_urgency_normal)));
        detailBinding.tvDetailDesc.setText(issue.getDescription());
        boolean hasReply = !issue.getAdminNote().isEmpty();
        detailBinding.tvDetailReplyLabel.setVisibility(View.VISIBLE);
        detailBinding.tvDetailReply.setText(hasReply ? issue.getAdminNote() : getString(R.string.issue_detail_no_reply));
        StringBuilder times = new StringBuilder(getString(R.string.issue_detail_created, IssueUi.time(issue.getCreatedAt())));
        if (!issue.getResolvedAt().isEmpty()) {
            times.append('\n').append(getString(R.string.issue_detail_resolved, IssueUi.time(issue.getResolvedAt())));
        } else if (!issue.getUpdatedAt().equals(issue.getCreatedAt())) {
            times.append('\n').append(getString(R.string.issue_detail_updated, IssueUi.time(issue.getUpdatedAt())));
        }
        detailBinding.tvDetailTimes.setText(times.toString());
    }

    private void confirmCancel(Issue issue) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.issue_cancel_title)
                .setMessage(R.string.issue_cancel_msg)
                .setPositiveButton(R.string.issue_btn_cancel, (d, w) ->
                        userViewModel.cancelIssue(issue.getId(), new UserViewModel.UpdateCallback() {
                            @Override
                            public void onSuccess() {
                                if (binding != null) {
                                    Toast.makeText(requireContext(), R.string.issue_cancel_ok, Toast.LENGTH_SHORT).show();
                                }
                            }

                            @Override
                            public void onError(String error) {
                                if (binding != null) Toast.makeText(requireContext(), error, Toast.LENGTH_LONG).show();
                            }
                        }))
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    @Override
    public void onDestroyView() {
        if (detailDialog != null) detailDialog.dismiss();
        super.onDestroyView();
        binding = null;
    }
}
