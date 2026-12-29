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
import com.waydirect.logic.AppearanceUi;
import com.waydirect.logic.GlassBlur;
import com.waydirect.logic.HomeLogic;
import com.waydirect.logic.UiChrome;

/**
 * Home tab — recent files grouped by day + shortcut chips to other tabs.
 *
 * <p>Android glue only: lifecycle, ViewBinding, adapter wiring and navigation.
 * All status text and screen-flow decisions live in {@link HomeLogic}.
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

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null) {
            binding.recentTransfersEmpty.setText(logic.recentTransferHint(requireContext()));
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    @Override
    public void onSeeMore(DaySection section) {
        toast(logic.seeMoreText(section));
    }

    @Override
    public void onFileClick(DaySection.FileEntry file) {
        FileOpenHelper.open(requireContext(), file.path);
    }

    // -------------------------------------------------------------------------
    // View wiring
    // -------------------------------------------------------------------------

    private void setupUI() {
        daysAdapter = new DaySectionAdapter(this);
        binding.homeDaysList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.homeDaysList.setAdapter(daysAdapter);

        binding.actionFiles.setOnClickListener(v -> onShortcut(HomeLogic.SHORTCUT_FILES));
        binding.actionTransfer.setOnClickListener(v -> onShortcut(HomeLogic.SHORTCUT_TRANSFER));
        binding.actionStorage.setOnClickListener(v -> onShortcut(HomeLogic.SHORTCUT_STORAGE));
        binding.actionTerminal.setOnClickListener(v -> onShortcut(HomeLogic.SHORTCUT_TERMINAL));

        binding.recentTransfersEmpty.setText(logic.recentTransferHint(requireContext()));
        loadDays();
    }

    private void onShortcut(String shortcutId) {
        HomeLogic.ShortcutAction action = logic.onShortcut(shortcutId);
        if (action.screenName != null) {
            ((MainActivity) requireActivity()).switchToScreen(action.screenName);
        } else {
            toast(action.message);
        }
    }

    private void loadDays() {
        logic.loadDays(requireContext(), new HomeLogic.Listener() {
            @Override
            public void onLoading(String statusText) {
                if (binding != null) binding.homeDaysStatus.setText(statusText);
            }

            @Override
            public void onResult(HomeLogic.DaysResult result) {
                if (binding == null) return;
                daysAdapter.submit(result.days);
                binding.homeDaysStatus.setText(result.statusText);
            }
        });
    }

    private void setupSidebar() {
        binding.btnOpenHomeDrawer.setOnClickListener(v ->
                binding.homeDrawerLayout.openDrawer(GravityCompat.END));
        binding.homeOptionsSidebar.sidebarTitle.setText(logic.sidebarTitle());
        applyAppearance(logic.initialAppearance(requireContext()));

        binding.homeOptionsSidebar.btnTheme.setOnClickListener(v ->
                applyAppearance(logic.cycleTheme(requireContext())));
        binding.homeOptionsSidebar.btnBlur.setOnClickListener(v ->
                applyAppearance(logic.toggleBlur(requireContext())));
    }

    private void applyAppearance(AppearanceUi.State state) {
        if (binding == null) return;
        binding.homeOptionsSidebar.themeLabel.setText(state.themeLabel);
        binding.homeOptionsSidebar.btnTheme.setText(state.themeButtonText);
        binding.homeOptionsSidebar.blurLabel.setText(state.blurLabel);
        binding.homeOptionsSidebar.btnBlur.setText(state.blurButtonText);
        if (state.themeChanged && getActivity() != null) UiChrome.apply(getActivity());
        if (state.blurApplied) {
            GlassBlur.applyFromPrefs(binding.homeOptionsSidebar.getRoot(), requireContext());
        }
        toast(state.toastMessage);
    }

    private void toast(String message) {
        if (message == null || getContext() == null) return;
        Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
    }
}
