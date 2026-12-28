package com.waydirect.screen;

import android.os.Bundle;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.GravityCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.waydirect.R;
import com.waydirect.databinding.FragmentFilesBinding;
import com.waydirect.logic.FilesLogic;
import com.waydirect.storage.FileMutator;

/**
 * Files screen.
 *
 * <p>Android glue only: lifecycle, ViewBinding, dialogs and row rendering.
 * Listing, search, parsing and file operations live in {@link FilesLogic}.
 */
public class FilesFragment extends Fragment {

    private FragmentFilesBinding binding;
    private FileAdapter adapter;
    private FilesLogic logic;
    private FilesLogic.Listener logicListener;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        binding = FragmentFilesBinding.inflate(inflater, container, false);
        logic = new FilesLogic();
        logicListener = createLogicListener();

        setupRecycler();
        setupDrawer();
        setupSearch();
        setupPathActions();
        logic.onScreenShown(requireContext(), logicListener);
        binding.currentPath.setText(logic.currentPath());
        return binding.getRoot();
    }

    private FilesLogic.Listener createLogicListener() {
        return new FilesLogic.Listener() {
            @Override
            public void onDirectoryLoaded(FilesLogic.DirectoryResult result) {
                if (binding == null) return;
                binding.currentPath.setText(result.path);
                if (result.message != null) {
                    Toast.makeText(getContext(), result.message, Toast.LENGTH_SHORT).show();
                }
                if (result.items.isEmpty()) {
                    showEmpty(true);
                } else {
                    showEmpty(false);
                    adapter.submitList(result.items);
                }
            }

            @Override
            public void onSearchStarted(FilesLogic.SearchStart start) {
                if (binding == null) return;
                if (!start.cachedItems.isEmpty()) {
                    adapter.submitList(start.cachedItems);
                }
                binding.searchResultsHeader.setVisibility(View.VISIBLE);
                binding.searchResultsHeader.setText("Searching…");
                showEmpty(false);
            }

            @Override
            public void onSearchFinished(FilesLogic.SearchResult result) {
                if (binding == null) return;
                if (result.message != null) {
                    Toast.makeText(getContext(), result.message, Toast.LENGTH_SHORT).show();
                }
                binding.searchResultsHeader.setVisibility(View.VISIBLE);
                binding.searchResultsHeader.setText(result.headerText);
                if (result.items.isEmpty()) {
                    showEmpty(true);
                } else {
                    showEmpty(false);
                    adapter.submitList(result.items);
                }
            }

            @Override
            public void onMessage(String message) {
                if (getContext() == null) return;
                Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
            }
        };
    }

    private void setupRecycler() {
        adapter = new FileAdapter();
        binding.fileList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.fileList.setAdapter(adapter);

        adapter.setOnItemClickListener(new FileAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(FileItem item) {
                if (item.directory) {
                    loadDirectory(item.path);
                } else {
                    FileOpenHelper.open(requireContext(), item.path);
                }
            }

            @Override
            public void onItemLongClick(FileItem item) {
                showItemOptions(item);
            }
        });
    }

    private void setupPathActions() {
        binding.currentPath.setOnLongClickListener(v -> {
            showCreateMenu();
            return true;
        });
        binding.btnFilesUp.setOnClickListener(v -> {
            String parent = logic.parentPath();
            if (parent != null) {
                loadDirectory(parent);
            } else {
                Toast.makeText(getContext(), "Already at the top", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showCreateMenu() {
        String[] options = {"New folder", "New file", "Cancel"};
        new AlertDialog.Builder(requireContext())
                .setTitle("In " + logic.currentPath())
                .setItems(options, (d, which) -> {
                    if (which == 0) promptCreate(true);
                    else if (which == 1) promptCreate(false);
                })
                .show();
    }

    private void promptCreate(boolean folder) {
        final EditText input = new EditText(requireContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint(folder ? "Folder name" : "File name (e.g. notes.txt)");

        new AlertDialog.Builder(requireContext())
                .setTitle(folder ? "New folder" : "New file")
                .setView(input)
                .setPositiveButton("Create", (d, w) -> {
                    String name = input.getText().toString().trim();
                    FileMutator.Result result = logic.createEntry(folder, name);
                    Toast.makeText(getContext(), result.message, Toast.LENGTH_SHORT).show();
                    if (result.ok) loadDirectory(logic.currentPath());
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showItemOptions(FileItem item) {
        final String[] options = item.directory
                ? new String[]{"Browse folder", "Rename", "Delete", "Cancel"}
                : new String[]{"Open file", "Open parent folder", "Rename", "Delete", "Cancel"};

        new AlertDialog.Builder(requireContext())
                .setTitle(item.name)
                .setItems(options, (dialog, which) -> {
                    if (item.directory) {
                        switch (which) {
                            case 0 -> loadDirectory(item.path);
                            case 1 -> promptRename(item);
                            case 2 -> confirmDelete(item);
                        }
                    } else {
                        switch (which) {
                            case 0 -> FileOpenHelper.open(requireContext(), item.path);
                            case 1 -> {
                                String parent = logic.parentOfPath(item.path);
                                if (parent != null) loadDirectory(parent);
                            }
                            case 2 -> promptRename(item);
                            case 3 -> confirmDelete(item);
                        }
                    }
                })
                .show();
    }

    private void promptRename(FileItem item) {
        final EditText input = new EditText(requireContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(item.name);

        new AlertDialog.Builder(requireContext())
                .setTitle("Rename")
                .setView(input)
                .setPositiveButton("Rename", (d, w) -> {
                    String newName = input.getText().toString().trim();
                    FileMutator.Result result = logic.rename(item, newName);
                    Toast.makeText(getContext(), result.message, Toast.LENGTH_SHORT).show();
                    if (result.ok) loadDirectory(logic.currentPath());
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDelete(FileItem item) {
        new AlertDialog.Builder(requireContext())
                .setTitle("Delete?")
                .setMessage(item.name + (item.directory
                        ? "\n\nFolder and all contents will be removed."
                        : ""))
                .setPositiveButton("Delete", (d, w) -> {
                    FileMutator.Result result = logic.delete(requireContext(), item);
                    Toast.makeText(getContext(), result.message, Toast.LENGTH_SHORT).show();
                    if (result.ok) loadDirectory(logic.currentPath());
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void setupDrawer() {
        binding.btnOpenDrawer.setOnClickListener(v ->
                binding.drawerLayout.openDrawer(GravityCompat.START)
        );

        refreshThemeMenuTitle();

        binding.leftDrawer.setNavigationItemSelectedListener(menuItem -> {
            int id = menuItem.getItemId();

            if (id == R.id.nav_theme) {
                String label = logic.cycleTheme(requireContext());
                Toast.makeText(getContext(), "Theme: " + label, Toast.LENGTH_SHORT).show();
                refreshThemeMenuTitle();
                // keep drawer open so user can cycle again
                return true;
            }

            if (id == R.id.nav_browse || id == R.id.nav_internal) {
                loadDirectory(logic.externalRootPath());
            } else if (id == R.id.nav_downloads) {
                loadDirectory(logic.downloadsPath());
            } else if (id == R.id.nav_images) {
                loadDirectory(logic.imagesPath());
            } else if (id == R.id.nav_videos) {
                loadDirectory(logic.videosPath());
            } else if (id == R.id.nav_documents) {
                loadDirectory(logic.documentsPath());
            } else if (id == R.id.nav_refresh) {
                loadDirectory(logic.currentPath());
            } else if (id == R.id.nav_external) {
                Toast.makeText(getContext(), "External / SD – coming soon", Toast.LENGTH_SHORT).show();
            }

            binding.drawerLayout.closeDrawer(GravityCompat.START);
            return true;
        });
    }

    private void refreshThemeMenuTitle() {
        if (binding == null) return;
        Menu menu = binding.leftDrawer.getMenu();
        MenuItem themeItem = menu.findItem(R.id.nav_theme);
        if (themeItem != null) {
            themeItem.setTitle(logic.themeLabel(requireContext()));
        }
    }

    private void setupSearch() {
        binding.searchResultsHeader.setVisibility(View.GONE);

        binding.searchInput.setOnEditorActionListener((v, actionId, event) -> {
            boolean isSearch = actionId == EditorInfo.IME_ACTION_SEARCH
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER);

            if (isSearch) {
                String query = binding.searchInput.getText() != null
                        ? binding.searchInput.getText().toString().trim()
                        : "";
                if (!query.isEmpty()) {
                    logic.search(requireContext(), query, logicListener);
                }
                return true;
            }
            return false;
        });
    }

    private void loadDirectory(String path) {
        if (binding == null) return;
        binding.currentPath.setText(path);
        binding.searchResultsHeader.setVisibility(View.GONE);
        showEmpty(false);
        binding.fileList.setVisibility(View.VISIBLE);
        logic.loadDirectory(requireContext(), path, logicListener);
    }

    private void showEmpty(boolean empty) {
        if (empty) {
            binding.fileList.setVisibility(View.GONE);
            binding.emptyState.setVisibility(View.VISIBLE);
            adapter.submitList(null);
        } else {
            binding.emptyState.setVisibility(View.GONE);
            binding.fileList.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
