package com.waydirect.screen;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.waydirect.databinding.ActivityImageBinding;
import com.waydirect.logic.FileNames;
import com.waydirect.logic.MediaLogic;

/**
 * Full-window image viewer — Android bitmap decoding + binding only.
 * Helper text and downsample calculation live in {@link MediaLogic}.
 */
public class ImageActivity extends AppCompatActivity {

    public static final String EXTRA_FILE_PATH = "file_path";

    private ActivityImageBinding binding;

    public static void open(Context context, String filePath) {
        Intent intent = new Intent(context, ImageActivity.class);
        intent.putExtra(EXTRA_FILE_PATH, filePath);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityImageBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        String path = getIntent().getStringExtra(EXTRA_FILE_PATH);
        if (path == null || path.isEmpty()) {
            Toast.makeText(this, MediaLogic.missingImagePathToast(), Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.btnClose.setOnClickListener(v -> finish());
        binding.imagePath.setText(path);
        binding.toolbar.setTitle(FileNames.of(path));

        loadImage(path);
    }

    private void loadImage(String path) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, bounds);

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = MediaLogic.imageSampleSize(bounds.outWidth, bounds.outHeight);
        Bitmap bitmap = BitmapFactory.decodeFile(path, opts);

        if (bitmap != null) {
            binding.imageView.setImageBitmap(bitmap);
            binding.placeholder.setVisibility(View.GONE);
        } else {
            binding.placeholder.setText(MediaLogic.imageLoadError(path));
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        binding = null;
    }
}
