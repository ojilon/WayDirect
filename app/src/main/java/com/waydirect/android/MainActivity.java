package com.waydirect.android;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.util.Log;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;

import com.waydirect.R;
import com.waydirect.bridge.NativeEngine;
import com.waydirect.databinding.ActivityMainBinding;
import com.waydirect.screen.*;          // we will move the Fragments here later
import com.waydirect.logic.ThemePrefs;  // temporary, will move later
import com.waydirect.logic.UiChrome;    // temporary

/**
 * Main entry Activity.
 * Only job: start the engine, ask for storage permission, and switch screens.
 */
public class MainActivity extends AppCompatActivity {

    private ActivityMainBinding binding;

    // Callback that receives the result when user returns from the system Settings screen
    private final ActivityResultLauncher<Intent> storagePermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> onStoragePermissionResult()
            );

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemePrefs.applyStored(this);
        super.onCreate(savedInstanceState);

        startNativeEngine();
        createUi();
        requestStoragePermissionIfNeeded();
        wireBottomNavigation();

        if (savedInstanceState == null) {
            switchToScreen("home");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        UiChrome.apply(this);
    }

    // ------------------------------------------------------------------
    // Public helpers (used by other screens)
    // ------------------------------------------------------------------

    /** Switch the visible screen by simple name. */
    public void switchToScreen(String screenName) {
        Fragment fragment = createFragmentFor(screenName);
        if (fragment == null) return;

        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.fragment_container, fragment)
                .commit();

        // Keep the bottom bar selection in sync
        int menuId = menuIdFor(screenName);
        if (menuId != 0) {
            binding.bottomNavigation.check(menuId);
            scrollBottomBarTo(menuId);
        }
    }

    // ------------------------------------------------------------------
    // Private – clear named steps
    // ------------------------------------------------------------------

    private void startNativeEngine() {
        NativeEngine.initEngine();
        NativeEngine.initAppPathsAsync(this, result ->
                Log.i("WayDirectNative", "initAppPaths: " + result));
    }

    private void createUi() {
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        UiChrome.apply(this);
    }

    private void wireBottomNavigation() {
        binding.bottomNavigation.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            String screen = screenNameFor(checkedId);
            if (screen != null) {
                switchToScreen(screen);
            }
        });
    }

    private Fragment createFragmentFor(String name) {
        switch (name) {
            case "home":      return new HomeFragment();
            case "storage":   return new StorageFragment();
            case "transfer":  return new TransferFragment();
            case "files":     return new FilesFragment();
            case "cleaner":   return new CleanerFragment();
            case "internals": return new InternalFragment();
            default:          return null;
        }
    }

    private String screenNameFor(int menuId) {
        if (menuId == R.id.nav_home)      return "home";
        if (menuId == R.id.nav_storage)   return "storage";
        if (menuId == R.id.nav_transfer)  return "transfer";
        if (menuId == R.id.nav_files)     return "files";
        if (menuId == R.id.nav_cleaner)   return "cleaner";
        if (menuId == R.id.nav_internals) return "internals";
        return null;
    }

    private int menuIdFor(String screenName) {
        switch (screenName) {
            case "home":      return R.id.nav_home;
            case "storage":   return R.id.nav_storage;
            case "transfer":  return R.id.nav_transfer;
            case "files":     return R.id.nav_files;
            case "cleaner":   return R.id.nav_cleaner;
            case "internals": return R.id.nav_internals;
            default:          return 0;
        }
    }

    private void scrollBottomBarTo(int menuId) {
        View item = binding.bottomNavigation.findViewById(menuId);
        if (item == null) return;

        binding.bottomNavScroll.post(() -> {
            int x = item.getLeft() - binding.bottomNavScroll.getWidth() / 4;
            binding.bottomNavScroll.smoothScrollTo(Math.max(0, x), 0);
        });
    }

    // ------------------------------------------------------------------
    // Storage permission (Android-specific noise kept in one place)
    // ------------------------------------------------------------------

    private void requestStoragePermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                openManageAllFilesSettings();
            }
        } else {
            requestLegacyStoragePermission();
        }
    }

    private void openManageAllFilesSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
            intent.addCategory("android.intent.category.DEFAULT");
            intent.setData(Uri.parse("package:" + getPackageName()));
            storagePermissionLauncher.launch(intent);
        } catch (Exception e) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
            storagePermissionLauncher.launch(intent);
        }
    }

    private void requestLegacyStoragePermission() {
        if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {

            requestPermissions(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
            }, 101);
        }
    }

    private void onStoragePermissionResult() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (Environment.isExternalStorageManager()) {
                Log.i("WayDirectStorage", "Manage All Files access granted");
            } else {
                Log.w("WayDirectStorage", "Manage All Files access denied");
            }
        }
    }
}