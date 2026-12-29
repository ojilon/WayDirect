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

/**
 * Files screen: thin Android glue for browsing, search, dialogs and the drawer.
 *
 * <p>All flow, status text and decisions live in {@link FilesLogic}.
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
        logicListener = this::render;

        setupRecycler();
        setupPathActions();
        setupDrawer();
        setupSearch();
        logic.onScreenShown(requireContext(), logicListener);
        binding.currentPath.setText(logic.currentPath());
        return binding.getRoot();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    // -------------------------------------------------------------------------
    // View wiring
    // -------------------------------------------------------------------------

    private void setupRecycler() {
        adapter = new FileAdapter();
        binding.fileList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.fileList.setAdapter(adapter);

        adapter.setOnItemClickListener(new FileAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(FileItem item) {
                FilesLogic.RowAction action = logic.onRowClick(item);
                if (action.type == FilesLogic.RowAction.Type.BROWSE) {
                    logic.loadDirectory(requireContext(), action.path, logicListener);
                } else {
                    FileOpenHelper.open(requireContext(), action.path);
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
        binding.btnFilesUp.setOnClickListener(v -> logic.goUp(requireContext(), logicListener));
    }

    private void setupDrawer() {
        binding.btnOpenDrawer.setOnClickListener(v ->
                binding.drawerLayout.openDrawer(GravityCompat.START));

        refreshThemeMenuTitle();

        binding.leftDrawer.setNavigationItemSelectedListener(menuItem -> {
            FilesLogic.DrawerAction action =
                    logic.onDrawerItemSelected(requireContext(), menuItem.getItemId());
            if (action == null) return true;

            if (action.type == FilesLogic.DrawerAction.Type.THEME) {
                refreshThemeMenuTitle();
                toast(action.appearance.toastMessage);
                return true; // keep drawer open so user can cycle again
            }
            if (action.type == FilesLogic.DrawerAction.Type.PATH) {
                logic.loadDirectory(requireContext(), action.path, logicListener);
            } else {
                toast(action.message);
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
            themeItem.setTitle(logic.themeMenuTitle(requireContext()));
        }
    }

    private void setupSearch() {
        binding.searchResultsHeader.setVisibility(View.GONE);

        binding.searchInput.setOnEditorActionListener((v, actionId, event) -> {
            boolean isSearch = actionId == EditorInfo.IME_ACTION_SEARCH
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER);

            if (isSearch) {
                logic.onSearchSubmitted(requireContext(), textOf(binding.searchInput), logicListener);
                return true;
            }
            return false;
        });
    }

    // -------------------------------------------------------------------------
    // Dialogs
    // -------------------------------------------------------------------------

    private void showCreateMenu() {
        new AlertDialog.Builder(requireContext())
                .setTitle(logic.createMenuTitle())
                .setItems(logic.createMenuOptions(), (d, which) -> {
                    Boolean folder = logic.createMenuChoice(which);
                    if (folder != null) promptCreate(folder);
                })
                .show();
    }

    private void promptCreate(boolean folder) {
        final EditText input = new EditText(requireContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint(logic.createInputHint(folder));

        new AlertDialog.Builder(requireContext())
                .setTitle(logic.createDialogTitle(folder))
                .setView(input)
                .setPositiveButton("Create", (d, w) -> logic.createEntry(
                        requireContext(), folder, textOf(input), logicListener))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showItemOptions(FileItem item) {
        new AlertDialog.Builder(requireContext())
                .setTitle(item.name)
                .setItems(logic.itemOptions(item), (dialog, which) -> {
                    FilesLogic.ItemOption option = logic.onItemOption(item, which);
                    if (option != null) handleItemOption(item, option);
                })
                .show();
    }

    private void handleItemOption(FileItem item, FilesLogic.ItemOption option) {
        switch (option.action) {
            case BROWSE_FOLDER, OPEN_PARENT -> {
                if (option.path != null) {
                    logic.loadDirectory(requireContext(), option.path, logicListener);
                }
            }
            case OPEN_FILE -> FileOpenHelper.open(requireContext(), option.path);
            case RENAME -> promptRename(item);
            case DELETE -> confirmDelete(item);
        }
    }

    private void promptRename(FileItem item) {
        final EditText input = new EditText(requireContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(item.name);

        new AlertDialog.Builder(requireContext())
                .setTitle(logic.renameDialogTitle())
                .setView(input)
                .setPositiveButton("Rename", (d, w) -> logic.rename(
                        requireContext(), item, textOf(input), logicListener))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDelete(FileItem item) {
        new AlertDialog.Builder(requireContext())
                .setTitle(logic.deleteDialogTitle())
                .setMessage(logic.deleteDialogMessage(item))
                .setPositiveButton("Delete", (d, w) -> logic.delete(
                        requireContext(), item, logicListener))
                .setNegativeButton("Cancel", null)
                .show();
    }

    // -------------------------------------------------------------------------
    // Rendering
    // -------------------------------------------------------------------------

    private void render(FilesLogic.ViewState state) {
        if (binding == null) return;
        if (state.currentPath != null) binding.currentPath.setText(state.currentPath);
        if (state.hasHeaderState) {
            if (state.headerText == null) {
                binding.searchResultsHeader.setVisibility(View.GONE);
            } else {
                binding.searchResultsHeader.setVisibility(View.VISIBLE);
                binding.searchResultsHeader.setText(state.headerText);
            }
        }
        if (state.showEmpty != null) {
            binding.emptyState.setVisibility(state.showEmpty ? View.VISIBLE : View.GONE);
            binding.fileList.setVisibility(state.showEmpty ? View.GONE : View.VISIBLE);
            if (state.showEmpty) adapter.submitList(null);
        }
        if (state.submitItems && !Boolean.TRUE.equals(state.showEmpty)) {
            adapter.submitList(state.items == null || state.items.isEmpty() ? null : state.items);
        }
        toast(state.message);
    }

    private static String textOf(EditText input) {
        return input.getText() != null ? input.getText().toString().trim() : "";
    }

    private void toast(String message) {
        if (message == null || getContext() == null) return;
        Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
    }
}
