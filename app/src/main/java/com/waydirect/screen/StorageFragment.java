package com.waydirect.screen;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.view.GravityCompat;
import androidx.fragment.app.Fragment;

import com.waydirect.databinding.FragmentStorageBinding;
import com.waydirect.logic.AppearanceUi;
import com.waydirect.logic.GlassBlur;
import com.waydirect.logic.StorageLogic;
import com.waydirect.logic.UiChrome;

/**
 * Storage tab — usage summary, free space, category sizes, ring chart.
 *
 * <p>Android glue only: lifecycle, ViewBinding and rendering of
 * {@link StorageLogic.StorageView} and {@link AppearanceUi.State}.
 */
public class StorageFragment extends Fragment {

    private FragmentStorageBinding binding;
    private StorageLogic logic;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        binding = FragmentStorageBinding.inflate(inflater, container, false);
        logic = new StorageLogic();
        setupButtons();
        setupSidebar();
        loadStats(false);
        return binding.getRoot();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    private void setupButtons() {
        binding.btnRefreshStorage.setOnClickListener(v -> loadStats(true));
    }

    private void loadStats(boolean force) {
        logic.loadStats(requireContext(), force, new StorageLogic.Listener() {
            @Override
            public void onLoading(String statusText) {
                if (binding != null) binding.storageSummary.setText(statusText);
            }

            @Override
            public void onResult(StorageLogic.StorageView view) {
                render(view);
            }
        });
    }

    private void render(StorageLogic.StorageView view) {
        if (binding == null) return;
        binding.storageSummary.setText(view.summary);
        binding.storageFree.setText(view.free);
        if (!view.ok) return;

        if (binding.catImages != null) binding.catImages.setText(view.images);
        if (binding.catVideos != null) binding.catVideos.setText(view.videos);
        if (binding.catAudio != null) binding.catAudio.setText(view.audio);
        if (binding.catDocuments != null) binding.catDocuments.setText(view.documents);
        if (binding.catSystem != null) binding.catSystem.setText(view.system);
        if (binding.catOthers != null) binding.catOthers.setText(view.others);
        if (binding.catTotal != null) binding.catTotal.setText(view.total);

        if (binding.storageRing != null) {
            binding.storageRing.setCategoryBytes(
                    view.imagesBytes,
                    view.videosBytes,
                    view.audioBytes,
                    view.documentsBytes,
                    view.systemBytes,
                    view.othersBytes);
        }
    }

    private void setupSidebar() {
        binding.btnOpenStorageDrawer.setOnClickListener(v ->
                binding.storageDrawerLayout.openDrawer(GravityCompat.END));
        binding.storageOptionsSidebar.sidebarTitle.setText(logic.sidebarTitle());
        applyAppearance(logic.initialAppearance(requireContext()));

        binding.storageOptionsSidebar.btnTheme.setOnClickListener(v ->
                applyAppearance(logic.cycleTheme(requireContext())));
        binding.storageOptionsSidebar.btnBlur.setOnClickListener(v ->
                applyAppearance(logic.toggleBlur(requireContext())));
    }

    private void applyAppearance(AppearanceUi.State state) {
        if (binding == null) return;
        binding.storageOptionsSidebar.themeLabel.setText(state.themeLabel);
        binding.storageOptionsSidebar.btnTheme.setText(state.themeButtonText);
        binding.storageOptionsSidebar.blurLabel.setText(state.blurLabel);
        binding.storageOptionsSidebar.btnBlur.setText(state.blurButtonText);
        if (state.themeChanged && getActivity() != null) UiChrome.apply(getActivity());
        if (state.blurApplied) {
            GlassBlur.applyFromPrefs(binding.storageOptionsSidebar.getRoot(), requireContext());
        }
        if (state.toastMessage != null && getContext() != null) {
            Toast.makeText(getContext(), state.toastMessage, Toast.LENGTH_SHORT).show();
        }
    }
}
