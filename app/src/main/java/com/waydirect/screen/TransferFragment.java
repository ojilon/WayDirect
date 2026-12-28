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

import com.waydirect.R;
import com.waydirect.databinding.FragmentTransferBinding;
import com.waydirect.logic.GlassBlur;
import com.waydirect.logic.TransferLogic;
import com.waydirect.logic.UiChrome;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Transfer screen — connection, download/upload, local search, browse-for-save,
 * recent history, and in-session queue.
 *
 * <p>Android glue only: lifecycle, ViewBinding, adapters, dialogs and drawer UI.
 * Network orchestration, search, queue persistence and transfer state live in
 * {@link TransferLogic}.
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
            public void onRecentRows(List<FileItem> rows) {
                renderRecentRows(rows);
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
                if (getContext() == null) return;
                Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onUploadMatches(List<String> matches) {
                if (binding == null) return;
                if (matches.size() == 1) {
                    confirmSingleUpload(matches.get(0));
                } else {
                    showMatchPicker(matches);
                }
            }
        };
    }

    // -------------------------------------------------------------------------
    // UI wiring
    // -------------------------------------------------------------------------

    private void setupUI() {
        binding.connectionDetails.setText(logic.targetLabel());
        binding.connectionStatus.setText("Not tested");
        updateSessionStats();
        updateSavePathLabel();
        updateThemeLabel();

        binding.btnTestConnection.setOnClickListener(v -> logic.testConnection(requireContext(), logicListener));
        binding.btnStartListener.setOnClickListener(v -> logic.startListener(requireContext(), logicListener));
        binding.btnDownload.setOnClickListener(v -> runDownload());
        binding.btnUpload.setOnClickListener(v -> runUploadSearch());

        binding.btnOpenTransferDrawer.setOnClickListener(v ->
                binding.transferDrawerLayout.openDrawer(GravityCompat.END));

        binding.btnChangeSave.setOnClickListener(v -> showBrowseTab());
        binding.btnRefreshIndexer.setOnClickListener(v -> logic.refreshIndexer(requireContext(), logicListener));
        binding.btnTheme.setOnClickListener(v -> {
            String label = logic.cycleTheme(requireContext());
            updateThemeLabel();
            if (getActivity() != null) UiChrome.apply(getActivity());
            Toast.makeText(getContext(), "Theme: " + label, Toast.LENGTH_SHORT).show();
        });
        binding.btnBlur.setOnClickListener(v -> {
            String message = logic.toggleBlur(requireContext());
            if (message == null) {
                Toast.makeText(getContext(), "Blur needs Android 12+", Toast.LENGTH_SHORT).show();
                return;
            }
            GlassBlur.applyFromPrefs(binding.transferSidebarRoot, requireContext());
            updateThemeLabel();
            Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
        });
        binding.btnBackToTransfer.setOnClickListener(v -> showTransferTab());
        binding.btnUseThisFolder.setOnClickListener(v -> {
            logic.useBrowseFolder();
            updateSavePathLabel();
            Toast.makeText(getContext(), "Save folder set", Toast.LENGTH_SHORT).show();
            showTransferTab();
            binding.transferDrawerLayout.closeDrawer(GravityCompat.END);
        });

        setupBrowseList();
        setupSearchTab();
        setupRecentList();
        setupSessionList();
        setupTabs();

        GlassBlur.applyFromPrefs(binding.transferSidebarRoot, requireContext());
        binding.transferTabs.check(R.id.tab_transfer);
    }

    private void setupTabs() {
        binding.transferTabs.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            if (checkedId == R.id.tab_guide) {
                binding.transferViewFlipper.setDisplayedChild(0);
            } else if (checkedId == R.id.tab_transfer) {
                binding.transferViewFlipper.setDisplayedChild(1);
            } else if (checkedId == R.id.tab_search) {
                binding.transferViewFlipper.setDisplayedChild(2);
            } else if (checkedId == R.id.tab_browse) {
                binding.transferViewFlipper.setDisplayedChild(3);
            } else if (checkedId == R.id.tab_network) {
                binding.transferViewFlipper.setDisplayedChild(4);
            }
        });
    }

    private void showTransferTab() {
        binding.transferTabs.check(R.id.tab_transfer);
    }

    private void showBrowseTab() {
        binding.transferTabs.check(R.id.tab_browse);
        loadBrowseDirectory(logic.browsePath());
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
                Toast.makeText(getContext(), item.details, Toast.LENGTH_SHORT).show();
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

    private void renderRecentRows(List<FileItem> rows) {
        if (binding == null) return;
        if (rows.isEmpty()) {
            binding.recentTransfersEmpty.setVisibility(View.VISIBLE);
            binding.recentTransfersEmpty.setText("No transfers yet");
            binding.recentTransfersList.setVisibility(View.GONE);
            recentAdapter.submitList(null);
            return;
        }
        binding.recentTransfersEmpty.setVisibility(View.GONE);
        binding.recentTransfersList.setVisibility(View.VISIBLE);
        recentAdapter.submitList(new ArrayList<>(rows));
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
                if (item.directory) {
                    loadBrowseDirectory(item.path);
                }
            }

            @Override
            public void onItemLongClick(FileItem item) {
                if (item.directory) {
                    logic.setSavePath(item.path);
                    updateSavePathLabel();
                    Toast.makeText(getContext(), "Save folder: " + item.name, Toast.LENGTH_SHORT).show();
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

    private void loadBrowseDirectory(String path) {
        logic.loadBrowseDirectory(path, logicListener);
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
                if (item.directory) {
                    logic.enterSearchFolder(item.path, logicListener);
                }
            }

            @Override
            public void onItemLongClick(FileItem item) {
                // no-op
            }
        });
        searchAdapter.setOnSelectionChangedListener(count -> updateSearchSendButton());

        binding.btnRunSearch.setOnClickListener(v -> runSearchTab());
        binding.btnSearchUp.setOnClickListener(v -> logic.searchUp(logicListener));
        binding.btnSearchSelect.setOnClickListener(v -> {
            boolean next = !searchAdapter.isSelectionMode();
            searchAdapter.setSelectionMode(next);
            binding.btnSearchSelect.setText(next ? "Cancel" : "Select");
            updateSearchSendButton();
        });
        binding.btnSearchSend.setOnClickListener(v -> uploadSearchSelected());
        updateSearchSendButton();
    }

    private void updateSearchSendButton() {
        if (binding == null) return;
        int n = searchAdapter.getSelectedPaths().size();
        binding.btnSearchSend.setEnabled(n > 0);
        binding.btnSearchSend.setText(n > 0 ? "Send (" + n + ")" : "Send");
    }

    private void runSearchTab() {
        String query = binding.searchInput.getText() != null
                ? binding.searchInput.getText().toString() : "";
        logic.searchTab(requireContext(), query, logicListener);
    }

    private void uploadSearchSelected() {
        List<String> selected = searchAdapter.getSelectedPaths();
        List<String> files = logic.filesToUpload(selected);
        if (files.isEmpty()) {
            Toast.makeText(getContext(), "Tick files to send first", Toast.LENGTH_SHORT).show();
            return;
        }
        searchAdapter.setSelectionMode(false);
        binding.btnSearchSelect.setText("Select");
        updateSearchSendButton();
        logic.uploadPaths(requireContext(), files, logicListener);
    }

    // -------------------------------------------------------------------------
    // Connection / network / transfer actions
    // -------------------------------------------------------------------------

    private void runDownload() {
        String name = binding.transferFilename.getText() != null
                ? binding.transferFilename.getText().toString() : "";
        logic.download(requireContext(), name, logicListener);
    }

    private void runUploadSearch() {
        String name = binding.transferFilename.getText() != null
                ? binding.transferFilename.getText().toString() : "";
        logic.uploadSearch(requireContext(), name, logicListener);
    }

    private void confirmSingleUpload(String absolutePath) {
        File file = new File(absolutePath);
        new AlertDialog.Builder(requireContext())
                .setTitle("Upload this file?")
                .setMessage(file.getName() + "\n\n" + absolutePath)
                .setPositiveButton("Confirm upload",
                        (d, w) -> logic.uploadFile(requireContext(), absolutePath, logicListener, null))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showMatchPicker(List<String> matches) {
        String[] labels = new String[matches.size()];
        for (int i = 0; i < matches.size(); i++) {
            File file = new File(matches.get(i));
            labels[i] = file.getName() + "  ·  " + file.getParent();
        }

        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_list_item_1,
                labels
        );

        new AlertDialog.Builder(requireContext())
                .setTitle("Choose file to upload (" + matches.size() + ")")
                .setAdapter(adapter, (dialog, which) ->
                        logic.uploadFile(requireContext(), matches.get(which), logicListener, null))
                .setNegativeButton("Cancel", null)
                .show();
    }

    // -------------------------------------------------------------------------
    // Theme / chrome
    // -------------------------------------------------------------------------

    private void updateThemeLabel() {
        if (binding == null) return;
        binding.themeLabel.setText(logic.themeLabel(requireContext()));
        binding.btnTheme.setText(logic.themeButtonText(requireContext()));
        binding.blurLabel.setText(logic.blurLabel(requireContext()));
        binding.btnBlur.setText(logic.blurButtonText());
    }

    // -------------------------------------------------------------------------
    // Small helpers
    // -------------------------------------------------------------------------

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
}
