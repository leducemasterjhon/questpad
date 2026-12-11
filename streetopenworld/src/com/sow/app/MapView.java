package com.sow.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** OpenStreetMap of Dagestan only, with coloured zones. */
final class MapView extends View {
    private static final int MIN_Z = 7, MAX_Z = 17;
    private final float ts;
    private double cx = Geo.mx(42.98), cy = Geo.my(42.98); // Makhachkala
    private double zoom = 9;
    private List<Store.Zone> zones = new ArrayList<>();
    private double meLat = Double.NaN, meLon;

    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(48 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private final Set<String> loading = Collections.synchronizedSet(new HashSet<>());
    private final ExecutorService net = Executors.newFixedThreadPool(4);
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final File dir;
    private final Paint tilePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint zp = new Paint(Paint.ANTI_ALIAS_FLAG), zs = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint me = new Paint(Paint.ANTI_ALIAS_FLAG), meRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint attr = new Paint(Paint.ANTI_ALIAS_FLAG), mask = new Paint();
    private final Rect dst = new Rect();
    private final RectF rf = new RectF();
    private final ScaleGestureDetector scaler;
    private final GestureDetector gestures;

    MapView(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        ts = 256 * Math.max(1f, d * 0.75f);
        dir = new File(c.getCacheDir(), "tiles");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        zs.setStyle(Paint.Style.STROKE);
        zs.setStrokeWidth(d);
        me.setColor(0xFF2979FF);
        meRing.setColor(0xFFFFFFFF);
        attr.setColor(0xFF333333);
        attr.setTextSize(11 * d);
        mask.setColor(0x66000000);
        scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector s) {
                setZoom(zoom + Math.log(s.getScaleFactor()) / Math.log(2));
                return true;
            }
        });
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                double world = world();
                cx += dx / world;
                cy += dy / world;
                clamp();
                invalidate();
                return true;
            }

            @Override public boolean onDoubleTap(MotionEvent e) {
                setZoom(Math.floor(zoom) + 1);
                return true;
            }
        });
    }

    void setZones(List<Store.Zone> z) {
        zones = z;
        invalidate();
    }

    void setMe(double lat, double lon) {
        meLat = lat;
        meLon = lon;
        invalidate();
    }

    void center(double lat, double lon, double z) {
        cx = Geo.mx(lon);
        cy = Geo.my(lat);
        setZoom(z);
    }

    /** Zooms to fit all zones. */
    void fitZones() {
        if (zones.isEmpty()) return;
        double a = 90, b = -90, c = 180, d = -180;
        for (Store.Zone z : zones) {
            a = Math.min(a, z.lat); b = Math.max(b, z.lat + Geo.CELL);
            c = Math.min(c, z.lon); d = Math.max(d, z.lon + Geo.CELL);
        }
        double w = Math.max(1, getWidth()), h = Math.max(1, getHeight());
        double spanX = Geo.mx(d) - Geo.mx(c), spanY = Geo.my(a) - Geo.my(b);
        double zx = Math.log(w * 0.8 / (ts * Math.max(spanX, 1e-6))) / Math.log(2);
        double zy = Math.log(h * 0.8 / (ts * Math.max(spanY, 1e-6))) / Math.log(2);
        cx = (Geo.mx(c) + Geo.mx(d)) / 2;
        cy = (Geo.my(a) + Geo.my(b)) / 2;
        setZoom(Math.min(Math.min(zx, zy), 16));
    }

    void shutdown() { net.shutdownNow(); }

    private double world() { return ts * Math.pow(2, zoom); }

    private void setZoom(double z) {
        zoom = Math.max(MIN_Z, Math.min(MAX_Z, z));
        clamp();
        invalidate();
    }

    private void clamp() {
        cx = Math.max(Geo.mx(Geo.LON_MIN), Math.min(Geo.mx(Geo.LON_MAX), cx));
        cy = Math.max(Geo.my(Geo.LAT_MAX), Math.min(Geo.my(Geo.LAT_MIN), cy));
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        scaler.onTouchEvent(e);
        if (!scaler.isInProgress()) gestures.onTouchEvent(e);
        return true;
    }

    private float sx(double mx) { return (float) (getWidth() / 2.0 + (mx - cx) * world()); }

    private float sy(double my) { return (float) (getHeight() / 2.0 + (my - cy) * world()); }

    @Override protected void onDraw(Canvas canvas) {
        canvas.drawColor(0xFFE8E4DC);
        int tz = (int) Math.max(MIN_Z, Math.min(MAX_Z, Math.round(zoom)));
        int n = 1 << tz;
        double world = world(), tile = world / n;
        double left = getWidth() / 2.0 - cx * world, top = getHeight() / 2.0 - cy * world;
        int x0 = (int) Math.floor(-left / tile), x1 = (int) Math.floor((getWidth() - left) / tile);
        int y0 = (int) Math.floor(-top / tile), y1 = (int) Math.floor((getHeight() - top) / tile);
        for (int ty = Math.max(0, y0); ty <= Math.min(n - 1, y1); ty++) {
            for (int tx = Math.max(0, x0); tx <= Math.min(n - 1, x1); tx++) {
                dst.set((int) Math.floor(left + tx * tile), (int) Math.floor(top + ty * tile),
                        (int) Math.ceil(left + (tx + 1) * tile), (int) Math.ceil(top + (ty + 1) * tile));
                Bitmap b = tile(tz, tx, ty);
                if (b != null) canvas.drawBitmap(b, null, dst, tilePaint);
            }
        }

        // darken everything outside Dagestan
        float l = sx(Geo.mx(Geo.LON_MIN)), r = sx(Geo.mx(Geo.LON_MAX));
        float t = sy(Geo.my(Geo.LAT_MAX)), btm = sy(Geo.my(Geo.LAT_MIN));
        canvas.drawRect(0, 0, getWidth(), t, mask);
        canvas.drawRect(0, btm, getWidth(), getHeight(), mask);
        canvas.drawRect(0, t, l, btm, mask);
        canvas.drawRect(r, t, getWidth(), btm, mask);

        for (Store.Zone z : zones) {
            int lv = z.level();
            int col = lv == 2 ? 0x00C853 : lv == 1 ? 0xFFD600 : 0xFF1744;
            rf.set(sx(Geo.mx(z.lon)), sy(Geo.my(z.lat + Geo.CELL)), sx(Geo.mx(z.lon + Geo.CELL)), sy(Geo.my(z.lat)));
            if (rf.right < 0 || rf.left > getWidth() || rf.bottom < 0 || rf.top > getHeight()) continue;
            zp.setColor(0x80000000 | col);
            zs.setColor(0xCC000000 | col);
            canvas.drawRect(rf, zp);
            if (rf.width() > 6) canvas.drawRect(rf, zs);
        }

        if (!Double.isNaN(meLat)) {
            float px = sx(Geo.mx(meLon)), py = sy(Geo.my(meLat));
            float d = getResources().getDisplayMetrics().density;
            canvas.drawCircle(px, py, 9 * d, meRing);
            canvas.drawCircle(px, py, 6 * d, me);
        }
        canvas.drawText("© OpenStreetMap", 8, getHeight() - 8, attr);
    }

    private Bitmap tile(int z, int x, int y) {
        final String key = z + "_" + x + "_" + y;
        Bitmap b = cache.get(key);
        if (b != null) return b;
        if (loading.add(key)) {
            net.execute(() -> {
                Bitmap got = load(key, z, x, y);
                loading.remove(key);
                if (got != null) {
                    cache.put(key, got);
                    ui.post(this::invalidate);
                }
            });
        }
        // while loading, stretch a parent tile
        for (int up = 1; up <= 3 && z - up >= 0; up++) {
            Bitmap p = cache.get((z - up) + "_" + (x >> up) + "_" + (y >> up));
            if (p != null) {
                int part = p.getWidth() >> up;
                int ox = (x & ((1 << up) - 1)) * part, oy = (y & ((1 << up) - 1)) * part;
                if (part <= 0) break;
                return Bitmap.createBitmap(p, ox, oy, part, part);
            }
        }
        return null;
    }

    private Bitmap load(String key, int z, int x, int y) {
        File f = new File(dir, key + ".png");
        if (f.isFile()) {
            Bitmap b = BitmapFactory.decodeFile(f.getPath());
            if (b != null) return b;
        }
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("https://tile.openstreetmap.org/" + z + "/" + x + "/" + y + ".png").openConnection();
            c.setRequestProperty("User-Agent", "StreetOpenWorld/1.0 (Android)");
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            if (c.getResponseCode() != 200) return null;
            File tmp = new File(dir, key + ".tmp");
            try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[16384];
                int k;
                while ((k = in.read(buf)) > 0) out.write(buf, 0, k);
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(f);
            return BitmapFactory.decodeFile(f.getPath());
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
