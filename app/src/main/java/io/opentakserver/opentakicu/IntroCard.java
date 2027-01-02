package io.opentakserver.opentakicu;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;
import com.pedro.encoder.input.gl.render.filters.object.ImageFilterRender;
import com.pedro.library.view.GlInterface;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** A bounded, opaque 16:9 card in the existing GL chain. Audio stays live. */
public final class IntroCard extends ImageFilterRender {
    private static final int WIDTH = 1280, HEIGHT = 720;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final GlInterface gl;
    private final Runnable finish = this::close;
    private boolean shown;
    private volatile boolean closed;

    private static File file(Context context) {
        return new File(context.getNoBackupFilesDir(), "intro.jpg");
    }

    public static boolean available(Context context) { return file(context).isFile(); }

    static RectF fit(int w, int h) {
        float scale = Math.min((float) WIDTH / w, (float) HEIGHT / h);
        float x = (WIDTH - w * scale) / 2, y = (HEIGHT - h * scale) / 2;
        return new RectF(x, y, WIDTH - x, HEIGHT - y);
    }

    // Called off the UI thread. No persistent permission or external file path is needed.
    public static synchronized void importImage(Context context, Uri uri) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, options);
        }
        if (options.outHeight <= 0 || options.outWidth <= options.outHeight) throw new IOException();
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (options.outWidth / options.inSampleSize > WIDTH * 2
                || options.outHeight / options.inSampleSize > HEIGHT * 2) options.inSampleSize *= 2;
        Bitmap source;
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            source = BitmapFactory.decodeStream(in, null, options);
        }
        if (source == null) throw new IOException();
        Bitmap card = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(card);
        canvas.drawColor(Color.rgb(7, 20, 38));
        canvas.drawBitmap(source, null, fit(source.getWidth(), source.getHeight()), new Paint(Paint.FILTER_BITMAP_FLAG));
        source.recycle();
        AtomicFile target = new AtomicFile(file(context));
        FileOutputStream out = target.startWrite();
        try {
            if (!card.compress(Bitmap.CompressFormat.JPEG, 94, out)) throw new IOException();
            target.finishWrite(out);
        } catch (IOException | RuntimeException failure) {
            target.failWrite(out);
            throw failure;
        } finally {
            card.recycle();
        }
    }

    static IntroCard start(Context context, GlInterface gl) {
        Bitmap bitmap = BitmapFactory.decodeFile(file(context).getPath());
        if (bitmap == null) return null;
        IntroCard card = new IntroCard(bitmap, gl);
        gl.addFilter(card);
        return card;
    }

    private IntroCard(Bitmap bitmap, GlInterface gl) {
        this.gl = gl;
        setImage(bitmap);
        setScale(100, 100);
        setPosition(0, 0);
    }

    @Override protected void drawFilter() {
        super.drawFilter();
        if (!shown && !closed) {
            shown = true;
            main.postDelayed(finish, 10_000);
        }
    }

    synchronized void close() {
        if (closed) return;
        closed = true;
        main.removeCallbacks(finish);
        gl.removeFilter(this);
    }
}
