package com.waydirect.screen;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.view.GravityCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.waydirect.android.MainActivity;
import com.waydirect.databinding.FragmentHomeBinding;
import com.waydirect.logic.GlassBlur;
import com.waydirect.logic.HomeLogic;
import com.waydirect.logic.UiChrome;

/**
 * Home tab — recent files grouped by day + shortcut chips to other tabs.
 *
 * <p>Android glue only: lifecycle, ViewBinding, adapter wiring and navigation.
 * Indexing/grouping, JSON parsing and label text live in {@link HomeLogic}.
 */
public class HomeFragment extends Fragment implements DaySectionAdapter.Listener {

    private FragmentHomeBinding binding;
    private DaySectionAdapter daysAdapter;
    private HomeLogic logic;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        binding = FragmentHomeBinding.inflate(inflater, container, false);
        logic = new HomeLogic();
        setupUI();
        setupSidebar();
        return binding.getRoot();
    }

    private void setupUI() {
        daysAdapter = new DaySectionAdapter(this);
        binding.homeDaysList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.homeDaysList.setAdapter(daysAdapter);

        wireShortcuts();
        refreshRecentTransfersHint();
        wireDayLoading();
    }

    private void wireDayLoading() {
        logic.loadDays(requireContext(), new HomeLogic.Listener() {
            @Override
            public void onLoading() {
                if (binding != null) {
                    binding.homeDaysStatus.setText("Indexing files…");
                }
            }

            @Override
            public void onResult(HomeLogic.DaysResult result) {
                if (binding == null) return;
                daysAdapter.submit(result.days);
                binding.homeDaysStatus.setText(result.statusText);
            }
        });
    }

    private void wireShortcuts() {
        binding.actionFiles.setOnClickListener(v ->
                ((MainActivity) requireActivity()).switchToScreen("files"));
        binding.actionTransfer.setOnClickListener(v ->
                ((MainActivity) requireActivity()).switchToScreen("transfer"));
        binding.actionStorage.setOnClickListener(v ->
                ((MainActivity) requireActivity()).switchToScreen("storage"));
        binding.actionTerminal.setOnClickListener(v ->
                Toast.makeText(getContext(), "Terminal – coming soon", Toast.LENGTH_SHORT).show());
    }

    private void setupSidebar() {
        binding.btnOpenHomeDrawer.setOnClickListener(v ->
                binding.homeDrawerLayout.openDrawer(GravityCompat.END));

        View panel = binding.homeOptionsSidebar.getRoot();
        binding.homeOptionsSidebar.sidebarTitle.setText("Home options");
        refreshAppearanceLabels();
        GlassBlur.applyFromPrefs(panel, requireContext());

        binding.homeOptionsSidebar.btnTheme.setOnClickListener(v -> {
            String label = logic.cycleTheme(requireContext());
            refreshAppearanceLabels();
            if (getActivity() != null) UiChrome.apply(getActivity());
            Toast.makeText(getContext(), "Theme: " + label, Toast.LENGTH_SHORT).show();
        });

        binding.homeOptionsSidebar.btnBlur.setOnClickListener(v -> {
            String message = logic.toggleBlur(requireContext());
            if (message == null) {
                Toast.makeText(getContext(), "Blur needs Android 12+", Toast.LENGTH_SHORT).show();
                return;
            }
            GlassBlur.applyFromPrefs(panel, requireContext());
            refreshAppearanceLabels();
            Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
        });
    }

    private void refreshAppearanceLabels() {
        if (binding == null) return;
        binding.homeOptionsSidebar.themeLabel.setText(logic.themeLabel(requireContext()));
        binding.homeOptionsSidebar.btnTheme.setText(logic.themeButtonText(requireContext()));
        binding.homeOptionsSidebar.blurLabel.setText(logic.blurLabel(requireContext()));
        binding.homeOptionsSidebar.btnBlur.setText(logic.blurButtonText());
    }

    @Override
    public void onSeeMore(DaySection section) {
        Toast.makeText(getContext(),
                "See more: " + section.day + " (" + section.files.size() + " files)",
                Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onFileClick(DaySection.FileEntry file) {
        FileOpenHelper.open(requireContext(), file.path);
    }

    private void refreshRecentTransfersHint() {
        if (binding == null) return;
        binding.recentTransfersEmpty.setText(logic.recentTransferHint(requireContext()));
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null) refreshRecentTransfersHint();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null; // drop ViewBinding so async callbacks cannot touch destroyed views
    }
}
