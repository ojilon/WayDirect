package com.waydirect.screen;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.view.GravityCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.waydirect.R;
import com.waydirect.databinding.FragmentCleanerBinding;
import com.waydirect.logic.AppearanceUi;
import com.waydirect.logic.CleanerLogic;
import com.waydirect.logic.GlassBlur;
import com.waydirect.logic.UiChrome;

import java.util.ArrayList;
import java.util.List;

/**
 * Cleaner screen: thin Android glue for the cleaner utilities.
 *
 * <p>All scan flow, status text, card states and appearance decisions live in
 * {@link CleanerLogic}; this Fragment wires views and renders view-state objects.
 */
public class CleanerFragment extends Fragment {

    private FragmentCleanerBinding binding;
    private FileAdapter adapter;
    private FileAdapter largeAdapter;
    private CleanerCardAdapter cardAdapter;
    private CleanerLogic logic;
    private CleanerLogic.Listener logicListener;

    // Start here: wire views, then kick off both scans; CleanerLogic owns the flow.
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle saved) {
        binding = FragmentCleanerBinding.inflate(inflater, container, false);
        logic = new CleanerLogic();
        logicListener = createLogicListener();

        setupLists();
        setupCardGrid();
        setupTabs();
        setupSidebar();

        binding.btnScanDuplicates.setOnClickListener(v -> scanDuplicates());
        binding.btnScanLarge.setOnClickListener(v -> scanLargeFiles());

        scanDuplicates();
        scanLargeFiles();
        return binding.getRoot();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    // -------------------------------------------------------------------------
    // Logic listener
    // -------------------------------------------------------------------------

    /** Receives duplicates/large view-state updates and forwards them to renderScan. */
    private CleanerLogic.Listener createLogicListener() {
        return new CleanerLogic.Listener() {
            @Override
            public void onDuplicatesUpdate(CleanerLogic.ScanResult result) {
                renderScan(result, adapter, binding.duplicatesEmpty);
            }

            @Override
            public void onLargeUpdate(CleanerLogic.ScanResult result) {
                renderScan(result, largeAdapter, binding.largeFilesEmpty);
            }
        };
    }

    private void scanDuplicates() {
        logic.scanDuplicates(requireContext(), logicListener);
    }

    private void scanLargeFiles() {
        logic.scanLargeFiles(requireContext(), logicListener);
    }

    // -------------------------------------------------------------------------
    // View wiring
    // -------------------------------------------------------------------------

    private void setupLists() {
        adapter = createFileAdapter(CleanerLogic.ScanTarget.DUPLICATES);
        setupList(binding.duplicatesList, adapter);
        binding.duplicatesList.addItemDecoration(
                new DuplicateGroupDecoration(adapter, requireContext()));

        largeAdapter = createFileAdapter(CleanerLogic.ScanTarget.LARGE);
        setupList(binding.largeFilesList, largeAdapter);
    }

    private void setupList(RecyclerView list, FileAdapter listAdapter) {
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setAdapter(listAdapter);
    }

    private FileAdapter createFileAdapter(CleanerLogic.ScanTarget target) {
        FileAdapter listAdapter = new FileAdapter();
        listAdapter.setOnItemClickListener(new FileAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(FileItem item) {
                FileOpenHelper.open(requireContext(), item.path);
            }

            @Override
            public void onItemLongClick(FileItem item) {
                confirmDelete(item, target == CleanerLogic.ScanTarget.LARGE);
            }
        });
        return listAdapter;
    }

    private void setupCardGrid() {
        List<CleanerCardAdapter.Card> cards = new ArrayList<>();
        for (CleanerLogic.CardSpec spec : logic.cardSpecs()) {
            cards.add(new CleanerCardAdapter.Card(
                    spec.title, spec.iconRes, spec.status, spec.enabled));
        }

        cardAdapter = new CleanerCardAdapter();
        binding.cleanerGrid.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        binding.cleanerGrid.setAdapter(cardAdapter);
        cardAdapter.submitCards(cards);
        cardAdapter.setOnCardClickListener(this::onCardClicked);
    }

    private void onCardClicked(int position) {
        CleanerLogic.CardClick click = logic.onCardClicked(position);
        if (click.tabId != 0) binding.cleanerTabs.check(click.tabId);
        if (click.action == CleanerLogic.CardAction.DUPLICATES) scanDuplicates();
        else if (click.action == CleanerLogic.CardAction.LARGE) scanLargeFiles();
        else toast(click.message);
    }

    private void setupTabs() {
        binding.cleanerTabs.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked) {
                binding.cleanerFlipper.setDisplayedChild(logic.flipperChildForTab(checkedId));
            }
        });
        binding.cleanerTabs.check(logic.initialTabId());
    }

    private void setupSidebar() {
        binding.btnOpenDuplicatesDrawer.setOnClickListener(v ->
                binding.duplicatesDrawerLayout.openDrawer(GravityCompat.END));
        binding.duplicatesOptionsSidebar.sidebarTitle.setText(logic.sidebarTitle());
        applyAppearance(logic.initialAppearance(requireContext()));

        binding.duplicatesOptionsSidebar.btnTheme.setOnClickListener(v ->
                applyAppearance(logic.cycleTheme(requireContext())));
        binding.duplicatesOptionsSidebar.btnBlur.setOnClickListener(v ->
                applyAppearance(logic.toggleBlur(requireContext())));
    }

    private void applyAppearance(AppearanceUi.State state) {
        if (binding == null) return;
        binding.duplicatesOptionsSidebar.themeLabel.setText(state.themeLabel);
        binding.duplicatesOptionsSidebar.btnTheme.setText(state.themeButtonText);
        binding.duplicatesOptionsSidebar.blurLabel.setText(state.blurLabel);
        binding.duplicatesOptionsSidebar.btnBlur.setText(state.blurButtonText);
        if (state.themeChanged && getActivity() != null) UiChrome.apply(getActivity());
        if (state.blurApplied) {
            GlassBlur.applyFromPrefs(binding.duplicatesOptionsSidebar.getRoot(), requireContext());
        }
        toast(state.toastMessage);
    }

    // -------------------------------------------------------------------------
    // Dialogs and rendering
    // -------------------------------------------------------------------------

    private void confirmDelete(FileItem item, boolean largeFile) {
        CleanerLogic.ConfirmPrompt prompt = logic.deletePrompt(item, largeFile);
        new AlertDialog.Builder(requireContext())
                .setTitle(prompt.title)
                .setMessage(prompt.message)
                .setPositiveButton(prompt.positiveLabel, (d, w) -> {
                    CleanerLogic.TrashResult result =
                            logic.moveToTrash(requireContext(), item, prompt.rescan);
                    toast(result.message);
                    rescanAfterTrash(result.rescan);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void rescanAfterTrash(CleanerLogic.ScanTarget target) {
        if (target == CleanerLogic.ScanTarget.DUPLICATES) scanDuplicates();
        else if (target == CleanerLogic.ScanTarget.LARGE) scanLargeFiles();
    }

    /** Pure rendering: toast, list/empty visibility, scan button and card status. */
    private void renderScan(CleanerLogic.ScanResult result, FileAdapter list, TextView empty) {
        if (binding == null) return;
        toast(result.message);
        if (result.emptyText != null) {
            empty.setText(result.emptyText);
            empty.setVisibility(View.VISIBLE);
            if (result.items != null) list.submitList(result.items.isEmpty() ? null : result.items);
        } else if (result.items != null) {
            empty.setVisibility(View.GONE);
            list.submitList(result.items);
        }
        binding.btnScanLarge.setEnabled(result.scanLargeEnabled);
        if (result.duplicateCardStatus != null) cardAdapter.setStatus(0, result.duplicateCardStatus);
        if (result.largeCardStatus != null) cardAdapter.setStatus(1, result.largeCardStatus);
    }

    private void toast(String message) {
        if (message == null || getContext() == null) return;
        Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
    }

    /** Small gap + thin rule before each new duplicate group (its "KEEP?" row). */
    private static final class DuplicateGroupDecoration extends RecyclerView.ItemDecoration {
        private final FileAdapter rows;
        private final int gapPx;
        private final Paint divider = new Paint();

        DuplicateGroupDecoration(FileAdapter rows, Context context) {
            this.rows = rows;
            gapPx = context.getResources().getDimensionPixelSize(R.dimen.spacing_md);
            divider.setColor(ContextCompat.getColor(context, R.color.waydirect_outline_variant));
            divider.setStrokeWidth(
                    context.getResources().getDimensionPixelSize(R.dimen.divider_thickness));
        }

        @Override
        public void getItemOffsets(@NonNull Rect outRect, @NonNull View view,
                                   @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
            outRect.top = isGroupStart(parent.getChildAdapterPosition(view)) ? gapPx : 0;
        }

        @Override
        public void onDraw(@NonNull Canvas canvas, @NonNull RecyclerView parent,
                           @NonNull RecyclerView.State state) {
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                if (!isGroupStart(parent.getChildAdapterPosition(child))) continue;
                float y = child.getTop() - gapPx + divider.getStrokeWidth();
                canvas.drawLine(parent.getPaddingLeft(), y,
                        parent.getWidth() - parent.getPaddingRight(), y, divider);
            }
        }

        /** CleanerLogic prefixes each duplicate group's keeper row with "KEEP? ". */
        private boolean isGroupStart(int position) {
            if (position <= 0) return false;
            FileItem item = rows.itemAt(position);
            return item != null && item.details.startsWith("KEEP? ");
        }
    }
}
