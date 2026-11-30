package com.example.truparkingapp;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.view.View;
import android.widget.ImageView;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

final class ProfilePhoto {

    private static final int PHOTO_SIZE = 256;
    private static final int MAX_PHOTO_BYTES = 160 * 1024;
    private static final Executor PHOTO_WORKER = Executors.newSingleThreadExecutor();

    private ProfilePhoto() {
    }

    static Task<byte[]> load(ContentResolver resolver, Uri uri) {
        return Tasks.call(PHOTO_WORKER, () -> {
            Bitmap bitmap = decode(resolver, uri);
            if (bitmap == null) {
                throw new IOException("Cannot open profile photo");
            }

            int width = bitmap.getWidth();
            int height = bitmap.getHeight();
            int edge = Math.min(width, height);
            Bitmap square = Bitmap.createBitmap(bitmap, (width - edge) / 2, (height - edge) / 2,
                    edge, edge);
            int outputSize = Math.min(PHOTO_SIZE, edge);
            Bitmap thumbnail = Bitmap.createScaledBitmap(square, outputSize, outputSize, true);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            if (!thumbnail.compress(Bitmap.CompressFormat.JPEG, 85, output)
                    || output.size() > MAX_PHOTO_BYTES) {
                throw new IOException("Cannot encode profile photo");
            }
            return output.toByteArray();
        });
    }

    private static Bitmap decode(ContentResolver resolver, Uri uri) throws IOException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri),
                    (decoder, info, source) -> {
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        int longestEdge = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                        decoder.setTargetSampleSize(Math.max(1, longestEdge / (PHOTO_SIZE * 2)));
                    });
        }

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream input = resolver.openInputStream(uri)) {
            BitmapFactory.decodeStream(input, null, options);
        }
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight)
                / options.inSampleSize > PHOTO_SIZE * 4) {
            options.inSampleSize *= 2;
        }
        options.inJustDecodeBounds = false;
        try (InputStream input = resolver.openInputStream(uri)) {
            return BitmapFactory.decodeStream(input, null, options);
        }
    }

    static void show(ImageView image, byte[] photo) {
        Bitmap bitmap = photo == null || photo.length > MAX_PHOTO_BYTES
                ? null : BitmapFactory.decodeByteArray(photo, 0, photo.length);
        if (bitmap == null) {
            image.setImageResource(R.drawable.ic_nav_details);
            image.setScaleType(ImageView.ScaleType.CENTER);
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        } else {
            image.setImageBitmap(bitmap);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        }
        image.setClipToOutline(true);
    }
}
