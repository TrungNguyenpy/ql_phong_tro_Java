package com.example.manager_room.ui.admin;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Issue;
import com.example.manager_room.data.repository.FirestoreListLiveData;
import com.example.manager_room.data.repository.LoadState;
import com.example.manager_room.databinding.FragmentAdminIssuesBinding;
import com.example.manager_room.ui.common.IssueAdapter;
import com.example.manager_room.util.IssueLogic;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sự cố của mọi phòng (Phần 6C-2). Không phải tab: mở từ thẻ "Sự cố mới" ở Tổng quan hoặc menu "Sự cố".
 * Mỗi chip trạng thái là một listener điều kiện bằng nhau (chip "Tất cả" nghe cả collection); lọc theo phòng
 * làm trong Java. Bộ lọc từ Tổng quan đi qua AdminNavState (consume ở onResume).
 */
public class AdminIssueFragment extends Fragment {
    private FragmentAdminIssuesBinding binding;
    private AdminViewModel vm;
    private AdminNavState navState;
    private IssueAdapter adapter;

    private String status = Issue.STATUS_OPEN;   // null = tất cả
    private String roomId = "";                  // "" = mọi phòng
    private String roomLabel = "";
    private FirestoreListLiveData<Issue> current;
    private List<Issue> list = new ArrayList<>();
    private boolean loaded = false;

    private final androidx.lifecycle.Observer<List<Issue>> listObserver = l -> {
        if (binding == null || l == null) return;
        loaded = true;
        list = l;
        render();
    };
    private final androidx.lifecycle.Observer<LoadState> stateObserver = st -> {
        if (binding == null || loaded || st == null) return;
        if (st.status == LoadState.Status.LOADING) {
            binding.stateAdminIssues.showLoading();
        } else if (st.status == LoadState.Status.ERROR) {
            binding.stateAdminIssues.showError(st, () -> { if (current != null) current.retry(); });
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentAdminIssuesBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        vm = new ViewModelProvider(this).get(AdminViewModel.class);
        navState = new ViewModelProvider(requireActivity()).get(AdminNavState.class);

        adapter = new IssueAdapter(issue -> IssueAdminDialogs.show(requireContext(), vm, issue), true);
        binding.rvAdminIssues.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvAdminIssues.setAdapter(adapter);
        binding.stateAdminIssues.setContentView(binding.rvAdminIssues);

        binding.chipGroupIssueStatus.setOnCheckedStateChangeListener((group, ids) -> {
            if (ids.isEmpty()) return;
            setStatus(statusOfChip(ids.get(0)));
        });
        binding.btnIssueRoomFilter.setOnClickListener(v -> showRoomPicker());
        attach();
        updateRoomButton();
    }

    @Override
    public void onResume() {
        super.onResume();
        // Bộ lọc yêu cầu từ Tổng quan (đọc xong xóa để lần mở sau không bị kẹt)
        String reqStatus = navState.consumeIssueStatus();
        String reqRoom = navState.consumeIssueRoom();
        if (!reqRoom.isEmpty()) {
            roomId = reqRoom;
            roomLabel = "";
            updateRoomButton();
        }
        if (!reqStatus.isEmpty()) {
            String s = "ALL".equals(reqStatus) ? null : reqStatus;
            binding.chipGroupIssueStatus.check(chipOf(s));
            if (!java.util.Objects.equals(s, status)) setStatus(s);
        } else if (!reqRoom.isEmpty()) {
            render();
        }
    }

    private int chipOf(String s) {
        if (s == null) return R.id.chipIssueAll;
        switch (s) {
            case Issue.STATUS_IN_PROGRESS: return R.id.chipIssueInProgress;
            case Issue.STATUS_DONE: return R.id.chipIssueDone;
            case Issue.STATUS_REJECTED: return R.id.chipIssueRejected;
            case Issue.STATUS_CANCELLED: return R.id.chipIssueCancelled;
            default: return R.id.chipIssueOpen;
        }
    }

    private String statusOfChip(int id) {
        if (id == R.id.chipIssueAll) return null;
        if (id == R.id.chipIssueInProgress) return Issue.STATUS_IN_PROGRESS;
        if (id == R.id.chipIssueDone) return Issue.STATUS_DONE;
        if (id == R.id.chipIssueRejected) return Issue.STATUS_REJECTED;
        if (id == R.id.chipIssueCancelled) return Issue.STATUS_CANCELLED;
        return Issue.STATUS_OPEN;
    }

    private void setStatus(String s) {
        if (java.util.Objects.equals(s, status) && current != null) return;
        status = s;
        attach();
    }

    // Đổi nguồn: gỡ observer của chip cũ, nghe chip mới (chip cũ tự dừng listener khi không còn ai nghe)
    private void attach() {
        if (current != null) {
            current.removeObserver(listObserver);
            current.getState().removeObserver(stateObserver);
        }
        loaded = false;
        list = new ArrayList<>();
        adapter.submitList(new ArrayList<>());
        binding.stateAdminIssues.showLoading();
        current = vm.getIssues(status);
        current.observe(getViewLifecycleOwner(), listObserver);
        current.getState().observe(getViewLifecycleOwner(), stateObserver);
    }

    private void render() {
        if (binding == null || !loaded) return;
        List<Issue> shown = IssueLogic.filter(list, null, roomId);
        adapter.submitList(shown);
        if (!roomId.isEmpty() && roomLabel.isEmpty()) {
            for (Issue i : list) {
                if (roomId.equals(i.getRoomId())) {
                    roomLabel = i.getRoomNumber();
                    updateRoomButton();
                    break;
                }
            }
        }
        if (list.isEmpty()) {
            binding.stateAdminIssues.showEmpty(R.string.issue_admin_empty_title, R.string.issue_admin_empty_msg,
                    R.drawable.ic_alert_triangle);
        } else if (shown.isEmpty()) {
            binding.stateAdminIssues.showEmpty(R.string.issue_admin_room_empty_title, R.string.issue_admin_room_empty_msg,
                    R.drawable.ic_alert_triangle);
        } else {
            binding.stateAdminIssues.showContent();
        }
    }

    private void updateRoomButton() {
        if (binding == null) return;
        binding.btnIssueRoomFilter.setText(roomId.isEmpty() ? getString(R.string.issue_filter_room_all)
                : getString(R.string.issue_filter_room_one, roomLabel.isEmpty() ? "…" : roomLabel));
    }

    // Danh sách phòng lấy từ các sự cố đang hiển thị (không cần thêm listener phòng)
    private void showRoomPicker() {
        Map<String, String> rooms = new LinkedHashMap<>();
        for (Issue i : list) {
            if (!i.getRoomId().isEmpty() && !rooms.containsKey(i.getRoomId())) {
                rooms.put(i.getRoomId(), i.getRoomNumber());
            }
        }
        List<String> ids = new ArrayList<>(rooms.keySet());
        ids.sort((a, b) -> rooms.get(a).compareToIgnoreCase(rooms.get(b)));
        String[] labels = new String[ids.size() + 1];
        labels[0] = getString(R.string.issue_filter_room_all);
        int checked = 0;
        for (int k = 0; k < ids.size(); k++) {
            labels[k + 1] = getString(R.string.issue_filter_room_one, rooms.get(ids.get(k)));
            if (ids.get(k).equals(roomId)) checked = k + 1;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.issue_filter_room_title)
                .setSingleChoiceItems(labels, checked, (dlg, which) -> {
                    if (which == 0) {
                        roomId = "";
                        roomLabel = "";
                    } else {
                        roomId = ids.get(which - 1);
                        roomLabel = rooms.get(roomId);
                    }
                    updateRoomButton();
                    render();
                    dlg.dismiss();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    @Override
    public void onDestroyView() {
        if (current != null) {
            current.removeObserver(listObserver);
            current.getState().removeObserver(stateObserver);
        }
        super.onDestroyView();
        binding = null;
    }
}
