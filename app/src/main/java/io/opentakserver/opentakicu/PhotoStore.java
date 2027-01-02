package io.opentakserver.opentakicu;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore.Images.Media;
import java.io.IOException;
import java.io.OutputStream;

final class PhotoStore {
    static Uri collection() {
        return Build.VERSION.SDK_INT >= 29
                ? Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
                : Media.EXTERNAL_CONTENT_URI;
    }

    static ContentValues jpeg(String name) {
        ContentValues values = new ContentValues();
        values.put(Media.DISPLAY_NAME, name);
        values.put(Media.MIME_TYPE, "image/jpeg");
        values.put(Media.DATE_TAKEN, System.currentTimeMillis());
        if (Build.VERSION.SDK_INT >= 29) values.put(Media.RELATIVE_PATH, "DCIM/MS LIVE PRO/");
        return values;
    }

    static void save(Context context, Bitmap bitmap) throws IOException {
        android.content.ContentResolver resolver = context.getContentResolver();
        ContentValues values = jpeg("MS_" + System.currentTimeMillis() + ".jpg");
        if (Build.VERSION.SDK_INT >= 29) values.put(Media.IS_PENDING, 1);
        Uri uri = resolver.insert(collection(), values);
        if (uri == null) throw new IOException();
        boolean published = false;
        try {
            try (OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null || !bitmap.compress(Bitmap.CompressFormat.JPEG, 98, out)) throw new IOException();
            }
            if (Build.VERSION.SDK_INT >= 29) {
                values.clear();
                values.put(Media.IS_PENDING, 0);
                if (resolver.update(uri, values, null, null) != 1) throw new IOException();
            }
            published = true;
        } finally {
            if (!published) resolver.delete(uri, null, null);
        }
    }
}
