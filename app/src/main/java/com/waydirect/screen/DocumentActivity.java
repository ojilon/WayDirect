package com.waydirect.screen;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.method.ScrollingMovementMethod;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.waydirect.databinding.ActivityDocumentBinding;
import com.waydirect.logic.PreviewLogic;

/**
 * Full-window document viewer (read-only).
 *
 * <p>Launch: {@code DocumentActivity.open(context, fullFilePath);}
 * All read flow, parsing and status text live in {@link PreviewLogic}.
 */
public class DocumentActivity extends AppCompatActivity {

    public static final String EXTRA_FILE_PATH = "file_path";

    private ActivityDocumentBinding binding;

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

        String filePath = getIntent().getStringExtra(EXTRA_FILE_PATH);
        if (filePath == null || filePath.isEmpty()) {
            Toast.makeText(this, PreviewLogic.missingDocumentPathToast(), Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.btnClose.setOnClickListener(v -> finish());
        binding.toolbar.setTitle(PreviewLogic.fileName(filePath));
        binding.docPath.setText(filePath);
        binding.placeholder.setMovementMethod(new ScrollingMovementMethod());
        binding.placeholder.setText(PreviewLogic.loadingText());

        PreviewLogic.load(this, filePath, PreviewLogic.DOCUMENT_MAX_BYTES, preview -> {
            if (isFinishing() || binding == null) return;
            binding.placeholder.setText(preview.text);
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        binding = null;
    }
}
