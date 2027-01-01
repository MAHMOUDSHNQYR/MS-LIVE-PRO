/*
 * Copyright (C) 2023 pedroSG94.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package io.opentakserver.opentakicu.utils;

import android.content.Context;
import android.media.MediaScannerConnection;
import android.os.Environment;

import java.io.File;

/**
 * Created by pedro on 21/06/17.
 * Get absolute path from onActivityResult
 * https://stackoverflow.com/questions/33295300/how-to-get-absolute-path-in-android-for-file
 */

public class PathUtils {

  public static File getRecordPath() {
    File storageDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM);
    return new File(storageDir.getAbsolutePath().concat("/MS LIVE PRO"));
  }

  public static File getRecordPath(Context context) {
    return context.getExternalFilesDir(null);
  }

  public static void updateGallery(Context context, String path) {
    MediaScannerConnection.scanFile(context, new String[]{path}, null, null);
  }

  @android.annotation.TargetApi(29)
  public static void publishVideo(Context context, File file) {
    android.content.ContentResolver resolver = context.getContentResolver();
    android.content.ContentValues values = new android.content.ContentValues();
    values.put(android.provider.MediaStore.Video.Media.DISPLAY_NAME, file.getName());
    values.put(android.provider.MediaStore.Video.Media.MIME_TYPE, "video/mp4");
    values.put(android.provider.MediaStore.Video.Media.RELATIVE_PATH, "DCIM/MS LIVE PRO");
    values.put(android.provider.MediaStore.Video.Media.IS_PENDING, 1);
    android.net.Uri uri = null;
    try {
      uri = resolver.insert(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
      if (uri == null) throw new java.io.IOException("MediaStore insert failed");
      try (java.io.OutputStream out = resolver.openOutputStream(uri)) {
        if (out == null) throw new java.io.IOException("MediaStore output unavailable");
        java.nio.file.Files.copy(file.toPath(), out);
      }
      values.clear();
      values.put(android.provider.MediaStore.Video.Media.IS_PENDING, 0);
      if (resolver.update(uri, values, null, null) != 1) throw new java.io.IOException("Publish failed");
      if (!file.delete()) android.util.Log.w("MS LIVE PRO", "Temporary video retained");
    } catch (java.io.IOException | RuntimeException e) {
      android.util.Log.e("MS LIVE PRO", "Video retained in app storage", e);
      if (uri != null) resolver.delete(uri, null, null);
    }
  }
}
