package com.waydirect.screen;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.method.ScrollingMovementMethod;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.waydirect.databinding.ActivityTextViewerBinding;
import com.waydirect.logic.PreviewLogic;

/**
 * Lightweight viewer for text-like files: .txt .json .md .html .htm .xml .csv .log .odin .java .c .h
 *
 * <p>Android glue only: toolbar, progress text and display. All read flow,
 * parsing and status text live in {@link PreviewLogic}.
 *
 * Launch: TextViewerActivity.open(context, absolutePath);
 */
public class TextViewerActivity extends AppCompatActivity {

    public static final String EXTRA_FILE_PATH = "file_path";

    private ActivityTextViewerBinding binding;

    public static void open(Context context, String filePath) {
        Intent intent = new Intent(context, TextViewerActivity.class);
        intent.putExtra(EXTRA_FILE_PATH, filePath);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityTextViewerBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        String filePath = getIntent().getStringExtra(EXTRA_FILE_PATH);
        if (filePath == null || filePath.isEmpty()) {
            Toast.makeText(this, PreviewLogic.missingPathToast(), Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        binding.toolbar.setTitle(PreviewLogic.fileName(filePath));
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.btnClose.setOnClickListener(v -> finish());
        binding.filePathLabel.setText(filePath);
        binding.content.setMovementMethod(new ScrollingMovementMethod());
        binding.content.setText(PreviewLogic.loadingText());

        PreviewLogic.load(this, filePath, PreviewLogic.TEXT_MAX_BYTES, preview -> {
            if (isFinishing() || binding == null) return;
            binding.content.setText(preview.text);
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        binding = null;
    }
}
