package io.opentakserver.opentakicu;

import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Surface;
import com.pedro.encoder.input.gl.render.filters.NoFilterRender;
import com.pedro.encoder.input.gl.render.filters.object.SurfaceFilterRender;
import com.pedro.library.view.GlInterface;

/** A single texture in the shared preview, encoder and recorder GL pipeline. */
final class MsTicker implements Runnable {
    static final String KEY = "ms_ticker";
    static final float HEIGHT_PERCENT = 10f;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final MsTickerRenderer renderer = new MsTickerRenderer();
    private final GlInterface gl;
    private final SurfaceFilterRender filter;
    private final String message;
    private volatile boolean closed;
    private long started;

    MsTicker(GlInterface gl, String message) {
        this.gl = gl;
        this.message = message;
        filter = new SurfaceFilterRender(texture -> {
            if (closed) return;
            // Only upload the strip, including on high resolution recordings.
            android.graphics.Point size = gl.getEncoderSize();
            texture.setDefaultBufferSize(size.x, Math.max(1, Math.round(size.y * HEIGHT_PERCENT / 100f)));
            main.removeCallbacks(this);
            started = SystemClock.elapsedRealtime();
            run();
        });
        filter.setScale(100f, HEIGHT_PERCENT);
        filter.setPosition(0f, 100f - HEIGHT_PERCENT);
        // Preview restarts clear the chain. Popup effects replace slot zero.
        if (gl.filtersCount() == 0) gl.addFilter(new NoFilterRender());
        gl.addFilter(filter);
    }

    @Override public void run() {
        Surface surface = filter.getSurface();
        if (closed || surface == null || !surface.isValid()) return;
        try {
            Canvas canvas = surface.lockCanvas(null);
            try {
                canvas.drawColor(0, PorterDuff.Mode.CLEAR);
                renderer.draw(canvas, canvas.getWidth(), canvas.getHeight(),
                        SystemClock.elapsedRealtime() - started, message);
            } finally {
                surface.unlockCanvasAndPost(canvas);
            }
        } catch (IllegalArgumentException | IllegalStateException | Surface.OutOfResourcesException e) {
            if (!closed) android.util.Log.w("MsTicker", "Surface unavailable", e);
            return;
        }
        if (!closed) main.postDelayed(this, 33);
    }

    void close() {
        closed = true;
        main.removeCallbacks(this);
        gl.removeFilter(filter);
    }
}
