package com.waydirect.screen;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.method.ScrollingMovementMethod;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.waydirect.bridge.NativeEngine;
import com.waydirect.bridge.RouteLogger;
import com.waydirect.databinding.ActivityTextViewerBinding;
import com.waydirect.logic.PreviewLogic;

/**
 * Lightweight viewer for text-like files: .txt .json .md .html .htm .xml .csv .log .odin .java .c .h
 *
 * Heavy read is done by native ACTION_READ_TEXT_FILE (capped, binary refused).
 * {@link PreviewLogic} parses/formats the reply; this screen only displays it.
 *
 * Launch: TextViewerActivity.open(context, absolutePath);
 */
public class TextViewerActivity extends AppCompatActivity {

    public static final String EXTRA_FILE_PATH = "file_path";
    private static final String ROUTE = "preview";
    private static final int MAX_BYTES = 256 * 1024;

    private ActivityTextViewerBinding binding;
    private String filePath;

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

        filePath = getIntent().getStringExtra(EXTRA_FILE_PATH);
        if (filePath == null || filePath.isEmpty()) {
            Toast.makeText(this, "No file path", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        binding.toolbar.setTitle(PreviewLogic.fileName(filePath));
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.btnClose.setOnClickListener(v -> finish());
        binding.filePathLabel.setText(filePath);
        binding.content.setMovementMethod(new ScrollingMovementMethod());
        binding.content.setText("Reading…");

        RouteLogger.step(this, ROUTE, "open", filePath);
        loadViaNative();
    }

    private void loadViaNative() {
        NativeEngine.readTextFileAsync(filePath, MAX_BYTES, rawJson -> {
            if (isFinishing() || binding == null) return;
            PreviewLogic.Preview preview = PreviewLogic.parse(rawJson, filePath);
            logPreview(preview);
            binding.content.setText(preview.text);
        });
    }

    private void logPreview(PreviewLogic.Preview preview) {
        if (preview.parseError != null) {
            RouteLogger.error(this, ROUTE, "parse " + preview.parseError);
        } else if (preview.nativeError != null) {
            RouteLogger.error(this, ROUTE, "native_error " + preview.nativeError);
        } else {
            RouteLogger.step(this, ROUTE, "ok", "chars=" + preview.text.length());
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        binding = null;
    }
}
