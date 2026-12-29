package com.waydirect.screen;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.GravityCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.waydirect.databinding.FragmentTransferBinding;
import com.waydirect.logic.AppearanceUi;
import com.waydirect.logic.GlassBlur;
import com.waydirect.logic.TransferLogic;
import com.waydirect.logic.UiChrome;

import java.util.ArrayList;
import java.util.List;

/**
 * Transfer screen — connection, download/upload, local search, browse-for-save,
 * recent history, and in-session queue.
 *
 * <p>Android glue only: lifecycle, ViewBinding, adapters, dialogs and drawer UI.
 * Every flow and status decision lives in {@link TransferLogic}.
 */
public class TransferFragment extends Fragment {

    private FragmentTransferBinding binding;
    private TransferLogic logic;
    private TransferLogic.Listener logicListener;

    private FileAdapter browseAdapter;
    private FileAdapter recentAdapter;
    private FileAdapter searchAdapter;
    private FileAdapter sessionAdapter;

    // -------------------------------------------------------------------------
    // Lifecycle
    // -------------------------------------------------------------------------

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        binding = FragmentTransferBinding.inflate(inflater, container, false);
        logic = new TransferLogic();
        logicListener = createLogicListener();
        setupUI();
        logic.ensureIndexWarm(requireContext());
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

    private TransferLogic.Listener createLogicListener() {
        return new TransferLogic.Listener() {
            @Override
            public void onLog(String line) {
                appendLog(line);
            }

            @Override
            public void onConnectionStatus(String text) {
                if (binding == null) return;
                binding.connectionStatus.setText(text);
            }

            @Override
            public void onTransferButtonsEnabled(boolean enabled) {
                setTransferButtonsEnabled(enabled);
            }

            @Override
            public void onSessionStats(String text) {
                if (binding == null) return;
                binding.sessionStats.setText(text);
            }

            @Override
            public void onBandwidthHint(String text) {
                if (binding == null) return;
                binding.bandwidthHint.setText(text);
            }

            @Override
            public void onSessionRows(List<FileItem> rows) {
                renderSessionRows(rows);
            }

            @Override
            public void onQueueActive(boolean active) {
                if (binding == null) return;
                binding.btnCancelQueue.setVisibility(active ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onQueueStatus(String text) {
                if (binding == null) return;
                binding.sessionQueueStatus.setText(text);
            }

            @Override
            public void onRecentRows(TransferLogic.RecentState state) {
                renderRecentRows(state);
            }

            @Override
            public void onBrowseRows(String path, List<FileItem> rows) {
                if (binding == null) return;
                binding.browseCurrentPath.setText(path);
                browseAdapter.submitList(new ArrayList<>(rows));
            }

            @Override
            public void onSearchHint(String hint) {
                if (binding == null) return;
                binding.searchResultsHint.setText(hint);
            }

            @Override
            public void onSearchRows(List<FileItem> rows, String hint) {
                if (binding == null) return;
                searchAdapter.submitList(new ArrayList<>(rows));
                binding.searchResultsHint.setText(hint);
            }

            @Override
            public void onToast(String message) {
                toast(message);
            }

            @Override
            public void onUploadMatches(TransferLogic.UploadMatchPrompt prompt) {
                if (binding == null) return;
                if (prompt.singlePath != null) {
                    confirmSingleUpload(prompt);
                } else {
                    showMatchPicker(prompt);
                }
            }
        };
    }

    // -------------------------------------------------------------------------
    // UI wiring
    // -------------------------------------------------------------------------

    private void setupUI() {
        binding.connectionDetails.setText(logic.targetLabel());
        binding.connectionStatus.setText(logic.initialConnectionStatus());
        updateSessionStats();
        updateSavePathLabel();
        applyAppearance(logic.initialAppearance(requireContext()));

        binding.btnTestConnection.setOnClickListener(v -> logic.testConnection(requireContext(), logicListener));
        binding.btnStartListener.setOnClickListener(v -> logic.startListener(requireContext(), logicListener));
        binding.btnDownload.setOnClickListener(v -> logic.download(
                requireContext(), textOf(binding.transferFilename), logicListener));
        binding.btnUpload.setOnClickListener(v -> logic.uploadSearch(
                requireContext(), textOf(binding.transferFilename), logicListener));

        binding.btnOpenTransferDrawer.setOnClickListener(v ->
                binding.transferDrawerLayout.openDrawer(GravityCompat.END));

        binding.btnChangeSave.setOnClickListener(v -> showBrowseTab());
        binding.btnRefreshIndexer.setOnClickListener(v -> logic.refreshIndexer(requireContext(), logicListener));
        binding.btnTheme.setOnClickListener(v -> applyAppearance(logic.cycleTheme(requireContext())));
        binding.btnBlur.setOnClickListener(v -> applyAppearance(logic.toggleBlur(requireContext())));
        binding.btnBackToTransfer.setOnClickListener(v -> showTransferTab());
        binding.btnUseThisFolder.setOnClickListener(v -> {
            toast(logic.useBrowseFolder());
            updateSavePathLabel();
            showTransferTab();
            binding.transferDrawerLayout.closeDrawer(GravityCompat.END);
        });

        setupBrowseList();
        setupSearchTab();
        setupRecentList();
        setupSessionList();
        setupTabs();
        binding.transferTabs.check(logic.initialTabId());
    }

    private void setupTabs() {
        binding.transferTabs.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked) {
                binding.transferViewFlipper.setDisplayedChild(logic.flipperChildForTab(checkedId));
            }
        });
    }

    private void showTransferTab() {
        binding.transferTabs.check(logic.transferTabId());
    }

    private void showBrowseTab() {
        binding.transferTabs.check(logic.browseTabId());
        logic.loadBrowseDirectory(logic.browsePath(), logicListener);
        if (!binding.transferDrawerLayout.isDrawerOpen(GravityCompat.END)) {
            binding.transferDrawerLayout.openDrawer(GravityCompat.END);
        }
    }

    // -------------------------------------------------------------------------
    // Session queue
    // -------------------------------------------------------------------------

    private void setupSessionList() {
        sessionAdapter = new FileAdapter();
        binding.sessionQueueList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.sessionQueueList.setAdapter(sessionAdapter);
        sessionAdapter.setOnItemClickListener(new FileAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(FileItem item) {
                toast(item.details);
            }

            @Override
            public void onItemLongClick(FileItem item) {
                // no-op
            }
        });
        binding.btnCancelQueue.setOnClickListener(v -> logic.cancelQueue(requireContext(), logicListener));
        logic.refreshSession(requireContext(), logicListener);
    }

    private void renderSessionRows(List<FileItem> rows) {
        if (binding == null) return;
        sessionAdapter.submitList(new ArrayList<>(rows));
        binding.sessionQueueEmpty.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        binding.sessionQueueList.setVisibility(rows.isEmpty() ? View.GONE : View.VISIBLE);
    }

    // -------------------------------------------------------------------------
    // Recent transfers
    // -------------------------------------------------------------------------

    private void setupRecentList() {
        recentAdapter = new FileAdapter();
        binding.recentTransfersList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.recentTransfersList.setAdapter(recentAdapter);
        recentAdapter.setOnItemClickListener(new FileAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(FileItem item) {
                binding.transferFilename.setText(item.name);
            }

            @Override
            public void onItemLongClick(FileItem item) {
                // no-op
            }
        });
        logic.refreshRecent(requireContext(), logicListener);
    }

    private void renderRecentRows(TransferLogic.RecentState state) {
        if (binding == null) return;
        if (state.rows.isEmpty()) {
            binding.recentTransfersEmpty.setVisibility(View.VISIBLE);
            binding.recentTransfersEmpty.setText(state.emptyText);
            binding.recentTransfersList.setVisibility(View.GONE);
            recentAdapter.submitList(null);
            return;
        }
        binding.recentTransfersEmpty.setVisibility(View.GONE);
        binding.recentTransfersList.setVisibility(View.VISIBLE);
        recentAdapter.submitList(new ArrayList<>(state.rows));
    }

    // -------------------------------------------------------------------------
    // Browse (save-folder picker)
    // -------------------------------------------------------------------------

    private void setupBrowseList() {
        browseAdapter = new FileAdapter();
        binding.browseFolderList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.browseFolderList.setAdapter(browseAdapter);

        browseAdapter.setOnItemClickListener(new FileAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(FileItem item) {
                TransferLogic.BrowseAction action = logic.onBrowseRowClick(item);
                if (action.path != null) {
                    logic.loadBrowseDirectory(action.path, logicListener);
                }
            }

            @Override
            public void onItemLongClick(FileItem item) {
                TransferLogic.BrowseAction action = logic.onBrowseRowLongClick(item);
                if (action.path != null) {
                    logic.setSavePath(action.path);
                    updateSavePathLabel();
                    toast(action.message);
                }
            }
        });

        binding.btnBrowseUp.setOnClickListener(v -> logic.browseUp(logicListener));

        binding.browseFilter.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (binding == null) return;
                browseAdapter.submitList(new ArrayList<>(
                        logic.setBrowseFilter(s != null ? s.toString() : "")));
            }
        });
    }

    private void updateSavePathLabel() {
        if (binding == null) return;
        binding.savePathHint.setText(logic.savePathLabel());
        if (binding.drawerSavePath != null) binding.drawerSavePath.setText(logic.savePath());
    }

    // -------------------------------------------------------------------------
    // Search tab (index-backed)
    // -------------------------------------------------------------------------

    private void setupSearchTab() {
        searchAdapter = new FileAdapter();
        binding.searchResultsList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.searchResultsList.setAdapter(searchAdapter);

        searchAdapter.setOnItemClickListener(new FileAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(FileItem item) {
                String folderPath = logic.folderPathForSearchRow(item);
                if (folderPath != null) {
                    logic.enterSearchFolder(folderPath, logicListener);
                }
            }

            @Override
            public void onItemLongClick(FileItem item) {
                // no-op
            }
        });
        searchAdapter.setOnSelectionChangedListener(count -> updateSearchSendButton());

        binding.btnRunSearch.setOnClickListener(v ->
                logic.searchTab(requireContext(), textOf(binding.searchInput), logicListener));
        binding.btnSearchUp.setOnClickListener(v -> logic.searchUp(logicListener));
        binding.btnSearchSelect.setOnClickListener(v -> {
            boolean next = !searchAdapter.isSelectionMode();
            searchAdapter.setSelectionMode(next);
            binding.btnSearchSelect.setText(logic.selectionButtonText(next));
            updateSearchSendButton();
        });
        binding.btnSearchSend.setOnClickListener(v -> uploadSearchSelected());
        updateSearchSendButton();
    }

    private void updateSearchSendButton() {
        if (binding == null) return;
        int count = searchAdapter.getSelectedPaths().size();
        binding.btnSearchSend.setEnabled(logic.canSendSelection(count));
        binding.btnSearchSend.setText(logic.sendButtonText(count));
    }

    private void uploadSearchSelected() {
        if (!logic.uploadSelected(requireContext(), searchAdapter.getSelectedPaths(), logicListener)) {
            return;
        }
        searchAdapter.setSelectionMode(false);
        binding.btnSearchSelect.setText(logic.selectionButtonText(false));
        updateSearchSendButton();
    }

    // -------------------------------------------------------------------------
    // Upload match dialogs
    // -------------------------------------------------------------------------

    private void confirmSingleUpload(TransferLogic.UploadMatchPrompt prompt) {
        new AlertDialog.Builder(requireContext())
                .setTitle(prompt.singleTitle)
                .setMessage(prompt.singleMessage)
                .setPositiveButton("Confirm upload",
                        (d, w) -> logic.uploadFile(requireContext(), prompt.singlePath, logicListener, null))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showMatchPicker(TransferLogic.UploadMatchPrompt prompt) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(), android.R.layout.simple_list_item_1, prompt.labels);

        new AlertDialog.Builder(requireContext())
                .setTitle(prompt.pickerTitle)
                .setAdapter(adapter, (dialog, which) ->
                        logic.uploadFile(requireContext(), prompt.paths.get(which), logicListener, null))
                .setNegativeButton("Cancel", null)
                .show();
    }

    // -------------------------------------------------------------------------
    // Appearance and small helpers
    // -------------------------------------------------------------------------

    private void applyAppearance(AppearanceUi.State state) {
        if (binding == null) return;
        binding.themeLabel.setText(state.themeLabel);
        binding.btnTheme.setText(state.themeButtonText);
        binding.blurLabel.setText(state.blurLabel);
        binding.btnBlur.setText(state.blurButtonText);
        if (state.themeChanged && getActivity() != null) UiChrome.apply(getActivity());
        if (state.blurApplied) GlassBlur.applyFromPrefs(binding.transferSidebarRoot, requireContext());
        toast(state.toastMessage);
    }

    private void setTransferButtonsEnabled(boolean enabled) {
        if (binding == null) return;
        binding.btnDownload.setEnabled(enabled);
        binding.btnUpload.setEnabled(enabled);
    }

    private void updateSessionStats() {
        if (binding == null) return;
        binding.sessionStats.setText(logic.sessionStatsText());
    }

    private void appendLog(String line) {
        if (binding == null) return;
        binding.transferLog.setText(binding.transferLog.getText() + line + "\n");
    }

    private static String textOf(android.widget.TextView view) {
        return view.getText() != null ? view.getText().toString() : "";
    }

    private void toast(String message) {
        if (message == null || getContext() == null) return;
        Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
    }
}
