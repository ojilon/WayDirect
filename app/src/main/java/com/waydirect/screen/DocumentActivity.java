package com.waydirect.screen;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.method.ScrollingMovementMethod;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.waydirect.bridge.NativeEngine;
import com.waydirect.databinding.ActivityDocumentBinding;
import com.waydirect.logic.PreviewLogic;

/**
 * Full-window document viewer (read-only).
 *
 * <p>How to launch from FilesFragment (or anywhere):
 * <pre>DocumentActivity.open(context, fullFilePath);</pre>
 *
 * <p>Text-like files are read through the native preview action (capped,
 * binary refused). {@link PreviewLogic} formats the reply; this screen only
 * displays it. Rich rendering via third_party engines remains a later step.
 */
public class DocumentActivity extends AppCompatActivity {

    public static final String EXTRA_FILE_PATH = "file_path";
    private static final int MAX_PREVIEW_BYTES = 64 * 1024;

    private ActivityDocumentBinding binding;
    private String filePath;

    /** Convenience launcher */
    public static void open(Context context, String filePath) {
        Intent intent = new Intent(context, DocumentActivity.class);
        intent.putExtra(EXTRA_FILE_PATH, filePath);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = ActivityDocumentBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        filePath = getIntent().getStringExtra(EXTRA_FILE_PATH);
        if (filePath == null || filePath.isEmpty()) {
            Toast.makeText(this, "No file path provided", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        setupToolbar();
        showFileInfo();
        loadPreview();
    }

    private void setupToolbar() {
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.btnClose.setOnClickListener(v -> finish());
        binding.toolbar.setTitle(PreviewLogic.fileName(filePath));
    }

    private void showFileInfo() {
        binding.docPath.setText(filePath);
    }

    /** Read-only preview through WayDirect_preview (action 19). No writes, ever. */
    private void loadPreview() {
        binding.placeholder.setMovementMethod(new ScrollingMovementMethod());
        binding.placeholder.setText("Reading…");
        NativeEngine.readTextFileAsync(filePath, MAX_PREVIEW_BYTES, rawJson -> {
            if (isFinishing() || binding == null) return;
            PreviewLogic.Preview preview = PreviewLogic.parse(rawJson, filePath);
            binding.placeholder.setText(preview.text);
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        binding = null;
    }
}
