package com.waydirect.screen;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.waydirect.bridge.NativeEngine;
import com.waydirect.bridge.PathRegistry;
import com.waydirect.databinding.FragmentInternalBinding;
import com.waydirect.logic.InternalLogic;

import java.util.ArrayList;
import java.util.List;

/**
 * Read-only browser for the private app home (index, cache, logs, manifest).
 *
 * <p>Android glue only: lifecycle, ViewBinding, adapter wiring and viewer launch.
 * Browsing rules live in {@link InternalLogic}.
 */
public class InternalFragment extends Fragment {

    private FragmentInternalBinding binding;
    private FileAdapter adapter;
    private InternalLogic logic;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        binding = FragmentInternalBinding.inflate(inflater, container, false);

        adapter = new FileAdapter();
        binding.fileList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.fileList.setAdapter(adapter);

        logic = new InternalLogic(PathRegistry.root(requireContext()));
        wireClicks();
        render(logic.onScreenShown());

        NativeEngine.initAppPathsAsync(requireContext(), result -> {
            if (binding == null || getContext() == null) return;
            render(logic.onRootResolved(PathRegistry.root(requireContext())));
        });
        return binding.getRoot();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    private void wireClicks() {
        adapter.setOnItemClickListener(new FileAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(FileItem item) {
                if (logic.onEntryClick(item.path) == InternalLogic.EntryAction.OPEN_FOLDER) {
                    render(logic.currentState());
                } else {
                    DocumentActivity.open(requireContext(), item.path);
                }
            }

            @Override
            public void onItemLongClick(FileItem item) {
                Toast.makeText(getContext(), logic.longPressMessage(), Toast.LENGTH_SHORT).show();
            }
        });

        binding.btnUp.setOnClickListener(v -> render(logic.userTappedUp()));
    }

    private void render(InternalLogic.DirectoryState state) {
        if (binding == null) return;

        binding.currentPath.setText(state.path);
        binding.btnUp.setEnabled(state.canGoUp);
        adapter.submitList(toRows(state.entries));

        binding.emptyState.setVisibility(state.isEmpty ? View.VISIBLE : View.GONE);
        binding.fileList.setVisibility(state.isEmpty ? View.GONE : View.VISIBLE);
    }

    private List<FileItem> toRows(List<InternalLogic.Entry> entries) {
        List<FileItem> rows = new ArrayList<>();
        for (InternalLogic.Entry entry : entries) {
            rows.add(new FileItem(
                    entry.name,
                    entry.path,
                    entry.details,
                    entry.directory,
                    entry.sizeBytes));
        }
        return rows;
    }
}
