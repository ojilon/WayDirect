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
import com.waydirect.logic.GlassBlur;
import com.waydirect.logic.StorageLogic;
import com.waydirect.logic.UiChrome;

/**
 * Storage tab — usage summary, free space, category sizes, ring chart.
 *
 * <p>Android glue only: lifecycle, ViewBinding and rendering of
 * {@link StorageLogic.StorageView}.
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

    private void setupButtons() {
        binding.btnRefreshStorage.setOnClickListener(v -> loadStats(true));
    }

    private void loadStats(boolean force) {
        logic.loadStats(requireContext(), force, new StorageLogic.Listener() {
            @Override
            public void onLoading() {
                if (binding != null) {
                    binding.storageSummary.setText("Calculating…");
                }
            }

            @Override
            public void onResult(StorageLogic.StorageView view) {
                if (binding == null) return;
                render(view);
            }
        });
    }

    private void render(StorageLogic.StorageView view) {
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

        View panel = binding.storageOptionsSidebar.getRoot();
        binding.storageOptionsSidebar.sidebarTitle.setText("Storage options");
        refreshAppearanceLabels();
        GlassBlur.applyFromPrefs(panel, requireContext());

        binding.storageOptionsSidebar.btnTheme.setOnClickListener(v -> {
            String label = logic.cycleTheme(requireContext());
            refreshAppearanceLabels();
            if (getActivity() != null) UiChrome.apply(getActivity());
            Toast.makeText(getContext(), "Theme: " + label, Toast.LENGTH_SHORT).show();
        });

        binding.storageOptionsSidebar.btnBlur.setOnClickListener(v -> {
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
        binding.storageOptionsSidebar.themeLabel.setText(logic.themeLabel(requireContext()));
        binding.storageOptionsSidebar.btnTheme.setText(logic.themeButtonText(requireContext()));
        binding.storageOptionsSidebar.blurLabel.setText(logic.blurLabel(requireContext()));
        binding.storageOptionsSidebar.btnBlur.setText(logic.blurButtonText());
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
