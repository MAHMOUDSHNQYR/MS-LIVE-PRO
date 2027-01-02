package io.opentakserver.opentakicu;

import android.content.Context;
import android.graphics.Rect;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CameraLayoutTest {
    private static void measure(View root, int width, int height) {
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, width, height);
    }

    private static Rect bounds(ViewGroup root, int id) {
        View v = root.findViewById(id);
        Rect rect = new Rect(0, 0, v.getWidth(), v.getHeight());
        root.offsetDescendantRectToMyCoords(v, rect);
        assertFalse("empty " + id, rect.isEmpty());
        assertTrue(rect.toString(), new Rect(0,0,root.getWidth(),root.getHeight()).contains(rect));
        return rect;
    }

    private static void touch(View root, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(1,2,action,x,y,0);
        try { assertTrue(root.dispatchTouchEvent(event)); }
        finally { event.recycle(); }
    }

    private void check(String lang, int w, int h) {
        boolean land = w > h;
        RuntimeEnvironment.setQualifiers(lang + "-w" + w + "dp-h" + h + "dp-" + (land ? "land" : "port") + "-mdpi");
        Context context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.OpenTAKICU);
        ViewGroup root = new android.widget.FrameLayout(context);
        root.setLayoutDirection(lang.equals("ar") ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        LayoutInflater.from(context).inflate(R.layout.camera2_fragment, root, true);
        ZoomDial zoom = root.findViewById(R.id.zoom_slider);
        zoom.range(.6f, 20, 1);
        TextView timer = root.findViewById(R.id.ms_timer);
        timer.setText("REC  01:23:45");
        ((TextView) root.findViewById(R.id.stream_path_name)).setText(context.getString(R.string.settings_summary_fps, "30"));
        for (boolean active : new boolean[]{false,true}) {
            for (int id : new int[]{R.id.infoOverlay,R.id.ms_modes,R.id.ms_tools})
                root.findViewById(id).setVisibility(active ? View.GONE : View.VISIBLE);
            for (int id : new int[]{R.id.ms_timer,R.id.ms_pause,R.id.ms_tools_toggle})
                root.findViewById(id).setVisibility(active ? View.VISIBLE : View.GONE);
            TextView signal = root.findViewById(R.id.ms_signal);
            signal.setVisibility(active ? View.VISIBLE : View.GONE);
            signal.setText(context.getString(R.string.ms_reconnecting) + "  -15 dBFS");
            measure(root,w,h);
            Rect preview = bounds(root,R.id.openGlView);
            if (active) {
                assertEquals(1,timer.getLineCount());
                assertTrue(preview.contains(bounds(root, R.id.ms_signal)));
                assertFalse(Rect.intersects(bounds(root,R.id.ms_timer), bounds(root,R.id.ms_signal)));
                assertTrue(preview.contains(bounds(root,R.id.ms_timer)));
            } else {
                assertTrue(preview.contains(bounds(root,R.id.ms_modes)));
                assertEquals(1, ((TextView) root.findViewById(R.id.stream_path_name)).getLineCount());
                for (int id : new int[]{R.id.flashlight,R.id.settingsButton,R.id.videoSource})
                    assertTrue(preview.contains(bounds(root,id)));
            }
            int previous = 0;
            for (int id : new int[]{R.id.switch_camera,R.id.b_start_stop,R.id.ms_pause,R.id.pictureButton}) {
                if (!active && id == R.id.ms_pause) continue;
                Rect button = bounds(root,id);
                assertEquals(1f, root.findViewById(id).getAlpha(), 0);
                assertTrue(button.width() >= 48 && button.height() >= 48);
                assertFalse(Rect.intersects(preview,button));
                if (land) {
                    assertTrue(button + " vs " + preview, button.left >= preview.right && button.top >= previous);
                    previous = button.bottom;
                }
            }
            Rect badge = bounds(root, R.id.zoom_slider);
            touch(root, MotionEvent.ACTION_DOWN, badge.centerX(), badge.centerY());
            touch(root, MotionEvent.ACTION_UP, badge.centerX(), badge.centerY());
            measure(root,w,h);
            Rect dial = bounds(root,R.id.zoom_slider);
            assertTrue(preview.contains(dial));
            assertTrue(land ? dial.width() > 100 : dial.height() > 100);
            if (!active) assertFalse(Rect.intersects(dial,bounds(root,R.id.ms_modes)));
            float[] ratio = {0};
            zoom.setListener(value -> ratio[0] = value);
            float x = land ? dial.right - 30 : dial.centerX() - 90;
            float y = land ? dial.centerY() + 68 : dial.bottom - 35;
            touch(root, MotionEvent.ACTION_DOWN, x, y);
            zoom.advance();
            float first = ratio[0];
            assertTrue(first >= .6f);
            x = land ? x : dial.centerX() + 90;
            y = land ? dial.centerY() - 68 : y;
            touch(root, MotionEvent.ACTION_MOVE, x, y);
            touch(root, MotionEvent.ACTION_UP, x, y);
            zoom.advance();
            assertTrue(ratio[0] > first && ratio[0] <= 20);
            zoom.performClick();
        }
    }

    @Test public void cameraCycleSkipsUnsupportedSurfacesAndWraps() {
        assertEquals(2, Camera2Service.nextCompatible(0, 4, i -> i == 2));
        assertEquals(0, Camera2Service.nextCompatible(3, 4, i -> true));
        assertEquals(1, Camera2Service.nextCompatible(1, 4, i -> false));
        assertEquals(0, Camera2Service.nextCompatible(0, 1, i -> true));
    }

    @Test public void photoControlsAndMediaMetadata() {
        RuntimeEnvironment.setQualifiers("ar-w568dp-h280dp-land-mdpi");
        Context context = new ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.OpenTAKICU);
        ViewGroup root = (ViewGroup) LayoutInflater.from(context).inflate(R.layout.ms_photo, null);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.findViewById(R.id.photo_flip).setVisibility(View.VISIBLE);
        root.findViewById(R.id.pro_panel).setVisibility(View.VISIBLE);
        ((android.widget.LinearLayout) root.findViewById(R.id.pro_rows)).addView(new TextView(context));
        measure(root,568,280);
        assertFalse(Rect.intersects(bounds(root,R.id.photo_capture), bounds(root,R.id.photo_flip)));
        assertTrue(bounds(root,R.id.still_preview).contains(bounds(root,R.id.pro_panel)));
        assertEquals("content://media/external_primary/images/media", PhotoStore.collection().toString());
        android.content.ContentValues jpeg = PhotoStore.jpeg("MS_1.jpg");
        assertEquals("image/jpeg", jpeg.getAsString(android.provider.MediaStore.Images.Media.MIME_TYPE));
        assertEquals("DCIM/MS LIVE PRO/", jpeg.getAsString(android.provider.MediaStore.Images.Media.RELATIVE_PATH));
    }

    @Test public void landscapeCompactArabic() { check("ar", 512, 272); }
    @Test public void landscapeWide() { check("en", 960, 420); }
    @Test public void landscapeArabic() { check("ar", 800, 360); }
    @Test public void landscapeEnglish() { check("en", 568, 280); }
    @Test public void portraitArabic() { check("ar",360,800); }
    @Test public void portraitEnglish() { check("en",320,568); }
}
