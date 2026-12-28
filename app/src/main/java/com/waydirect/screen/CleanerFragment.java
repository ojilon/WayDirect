// CleanerFragment.java — home of the file-cleaner utilities.
// Today it hosts the duplicates scan directly; per TRANSFER_CLEANER_PLAN.md
// it grows a card grid + sideways utility tabs (duplicates first).
package com.waydirect.screen;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.GravityCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.waydirect.R;
import com.waydirect.databinding.FragmentCleanerBinding;
import com.waydirect.logic.CleanerLogic;
import com.waydirect.logic.GlassBlur;
import com.waydirect.logic.UiChrome;
import com.waydirect.storage.FileMutator;

import java.util.ArrayList;
import java.util.List;

/**
 * Cleaner screen.
 *
 * <p>Android glue only: lifecycle, ViewBinding, adapters and confirmation
 * dialogs. Scan parsing/formatting and trash moves live in {@link CleanerLogic}.
 */
public class CleanerFragment extends Fragment {

    private FragmentCleanerBinding binding;
    private FileAdapter adapter;
    private FileAdapter largeAdapter;
    private CleanerCardAdapter cardAdapter;
    private final List<CleanerCardAdapter.Card> cards = new ArrayList<>();
    private CleanerLogic logic;
    private CleanerLogic.Listener logicListener;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle saved) {
        binding = FragmentCleanerBinding.inflate(inflater, container, false);
        logic = new CleanerLogic();
        logicListener = createLogicListener();

        adapter = new FileAdapter();
        binding.duplicatesList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.duplicatesList.setAdapter(adapter);
        adapter.setOnItemClickListener(new FileAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(FileItem item) {
                FileOpenHelper.open(requireContext(), item.path);
            }

            @Override
            public void onItemLongClick(FileItem item) {
                confirmDeleteOne(item);
            }
        });

        largeAdapter = new FileAdapter();
        binding.largeFilesList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.largeFilesList.setAdapter(largeAdapter);
        largeAdapter.setOnItemClickListener(new FileAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(FileItem item) {
                FileOpenHelper.open(requireContext(), item.path);
            }

            @Override
            public void onItemLongClick(FileItem item) {
                confirmDeleteLarge(item);
            }
        });

        setupSidebar();
        setupCardGrid();
        setupTabs();

        binding.btnScanDuplicates.setOnClickListener(v -> scan());
        binding.btnScanLarge.setOnClickListener(v -> scanLargeFiles());

        scan();
        scanLargeFiles();
        return binding.getRoot();
    }

    private CleanerLogic.Listener createLogicListener() {
        return new CleanerLogic.Listener() {
            @Override
            public void onDuplicateScanStarted() {
                if (binding == null) return;
                binding.duplicatesEmpty.setText("Scanning…");
                binding.duplicatesEmpty.setVisibility(View.VISIBLE);
            }

            @Override
            public void onDuplicatesResult(CleanerLogic.ScanResult result) {
                if (binding == null) return;
                if (result.message != null) {
                    Toast.makeText(getContext(), result.message, Toast.LENGTH_SHORT).show();
                }
                if (result.emptyText != null) {
                    binding.duplicatesEmpty.setText(result.emptyText);
                    binding.duplicatesEmpty.setVisibility(View.VISIBLE);
                    if (result.items != null) {
                        adapter.submitList(result.items.isEmpty() ? null : result.items);
                    }
                } else if (result.items != null) {
                    binding.duplicatesEmpty.setVisibility(View.GONE);
                    adapter.submitList(result.items);
                }
                updateCardStatus();
            }

            @Override
            public void onLargeScanStarted() {
                if (binding == null) return;
                binding.largeFilesEmpty.setText("Scanning…");
                binding.largeFilesEmpty.setVisibility(View.VISIBLE);
                binding.btnScanLarge.setEnabled(false);
            }

            @Override
            public void onLargeResult(CleanerLogic.ScanResult result) {
                if (binding == null) return;
                binding.btnScanLarge.setEnabled(true);
                if (result.message != null) {
                    Toast.makeText(getContext(), result.message, Toast.LENGTH_SHORT).show();
                }
                if (result.emptyText != null) {
                    binding.largeFilesEmpty.setText(result.emptyText);
                    binding.largeFilesEmpty.setVisibility(View.VISIBLE);
                    if (result.items != null) {
                        largeAdapter.submitList(result.items.isEmpty() ? null : result.items);
                    }
                } else if (result.items != null) {
                    binding.largeFilesEmpty.setVisibility(View.GONE);
                    largeAdapter.submitList(result.items);
                }
                updateCardStatus();
            }
        };
    }

    private void scan() {
        logic.scanDuplicates(requireContext(), logicListener);
    }

    private void scanLargeFiles() {
        logic.scanLargeFiles(requireContext(), logicListener);
    }

    private void setupCardGrid() {
        cards.add(new CleanerCardAdapter.Card(
                "Duplicates", R.drawable.ic_nav_cleaner, "Find repeated files", true));
        cards.add(new CleanerCardAdapter.Card(
                "Large files", R.drawable.ic_file, "Files over 10 MB", true));
        cards.add(new CleanerCardAdapter.Card(
                "More soon", android.R.drawable.ic_menu_add, "New utilities land here", false));

        cardAdapter = new CleanerCardAdapter();
        binding.cleanerGrid.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        binding.cleanerGrid.setAdapter(cardAdapter);
        cardAdapter.submitCards(cards);
        cardAdapter.setOnCardClickListener(position -> {
            if (position == 0) {
                binding.cleanerTabs.check(R.id.tab_duplicates);
                scan();
            } else if (position == 1) {
                binding.cleanerTabs.check(R.id.tab_large);
                scanLargeFiles();
            } else {
                Toast.makeText(getContext(), "More utilities coming", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void setupTabs() {
        binding.cleanerTabs.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            if (checkedId == R.id.tab_duplicates) binding.cleanerFlipper.setDisplayedChild(1);
            else if (checkedId == R.id.tab_large) binding.cleanerFlipper.setDisplayedChild(2);
            else binding.cleanerFlipper.setDisplayedChild(0);
        });
        binding.cleanerTabs.check(R.id.tab_utilities);
    }

    private void setupSidebar() {
        binding.btnOpenDuplicatesDrawer.setOnClickListener(v ->
                binding.duplicatesDrawerLayout.openDrawer(GravityCompat.END));

        View panel = binding.duplicatesOptionsSidebar.getRoot();
        binding.duplicatesOptionsSidebar.sidebarTitle.setText("Cleaner options");
        refreshAppearanceLabels();
        GlassBlur.applyFromPrefs(panel, requireContext());

        binding.duplicatesOptionsSidebar.btnTheme.setOnClickListener(v -> {
            String label = logic.cycleTheme(requireContext());
            refreshAppearanceLabels();
            if (getActivity() != null) UiChrome.apply(getActivity());
            Toast.makeText(getContext(), "Theme: " + label, Toast.LENGTH_SHORT).show();
        });

        binding.duplicatesOptionsSidebar.btnBlur.setOnClickListener(v -> {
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
        binding.duplicatesOptionsSidebar.themeLabel.setText(logic.themeLabel(requireContext()));
        binding.duplicatesOptionsSidebar.btnTheme.setText(logic.themeButtonText(requireContext()));
        binding.duplicatesOptionsSidebar.blurLabel.setText(logic.blurLabel(requireContext()));
        binding.duplicatesOptionsSidebar.btnBlur.setText(logic.blurButtonText());
    }

    private void confirmDeleteOne(FileItem item) {
        new AlertDialog.Builder(requireContext())
                .setTitle("Move this copy to holding?")
                .setMessage(item.path + "\nHeld 30 days under files/WayDirect/trash — not permanent.")
                .setPositiveButton("Move to holding", (d, w) -> {
                    FileMutator.Result result = logic.moveToTrash(requireContext(), item);
                    Toast.makeText(getContext(), result.message, Toast.LENGTH_SHORT).show();
                    if (result.ok) {
                        scan();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDeleteLarge(FileItem item) {
        new AlertDialog.Builder(requireContext())
                .setTitle("Move large file to holding?")
                .setMessage(item.name + "\n" + item.details)
                .setPositiveButton("Move to holding", (d, w) -> {
                    FileMutator.Result result = logic.moveToTrash(requireContext(), item);
                    Toast.makeText(getContext(), result.message, Toast.LENGTH_SHORT).show();
                    if (result.ok) {
                        scanLargeFiles();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void updateCardStatus() {
        if (cardAdapter == null) return;
        cardAdapter.setStatus(0, logic.duplicateCardStatus());
        cardAdapter.setStatus(1, logic.largeCardStatus());
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
