package com.sow.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public final class MainActivity extends Activity {
    private static final int REQ = 1;
    private MapView map;
    private TextView btn, info, counts;
    private final Handler h = new Handler(Looper.getMainLooper());
    private float d;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        d = getResources().getDisplayMetrics().density;
        getWindow().setStatusBarColor(0xFF101418);
        FrameLayout root = new FrameLayout(this);
        map = new MapView(this);
        root.addView(map);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(dp(16), dp(12), dp(16), dp(12));
        top.setBackground(round(0xE6101418, 18));
        TextView title = text("StreetOpenWorld · Дагестан", 18, 0xFFFFFFFF, true);
        info = text("", 14, 0xFFB0BEC5, false);
        counts = text("", 14, 0xFFFFFFFF, false);
        top.addView(title);
        top.addView(info);
        top.addView(counts);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        tp.setMargins(dp(12), dp(12), dp(12), 0);
        root.addView(top, tp);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER);
        btn = text("", 18, 0xFFFFFFFF, true);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(28), dp(16), dp(28), dp(16));
        btn.setOnClickListener(v -> toggle());
        TextView clear = text("🗑", 20, 0xFFFFFFFF, false);
        clear.setGravity(Gravity.CENTER);
        clear.setBackground(round(0xE6263238, 28));
        clear.setOnClickListener(v -> askClear());
        bottom.addView(btn, new LinearLayout.LayoutParams(0, dp(58), 1f));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(58), dp(58));
        cp.leftMargin = dp(10);
        bottom.addView(clear, cp);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        bp.setMargins(dp(16), 0, dp(16), dp(20));
        root.addView(bottom, bp);
        setContentView(root);

        if (!TrackService.running) showZones(false);
        refresh();
    }

    private void toggle() {
        if (TrackService.running) {
            stopService(new Intent(this, TrackService.class));
            TrackService.running = false;
            h.postDelayed(() -> { showZones(true); refresh(); }, 300);
        } else {
            start();
        }
        refresh();
    }

    private void start() {
        List<String> need = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.ACCESS_FINE_LOCATION);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        if (!need.isEmpty() && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.ACCESS_COARSE_LOCATION);
            requestPermissions(need.toArray(new String[0]), REQ);
            return;
        }
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), REQ + 1);
        LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (lm != null && !lm.isProviderEnabled(LocationManager.GPS_PROVIDER) && !lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            new AlertDialog.Builder(this).setMessage("Включите геолокацию (GPS) в настройках телефона.")
                    .setPositiveButton("Открыть", (x, y) -> startActivity(new Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)))
                    .setNegativeButton("Отмена", null).show();
            return;
        }
        Intent i = new Intent(this, TrackService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
        TrackService.running = true;
        map.setZones(new ArrayList<>()); // zones appear after "stop"
        refresh();
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (code == REQ) {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) start();
            else info.setText("Без доступа к геолокации приложение не может работать");
        }
    }

    private void showZones(boolean fit) {
        List<Store.Zone> z = Store.zones(this);
        map.setZones(z);
        int g = 0, y = 0, r = 0;
        for (Store.Zone x : z) { int lv = x.level(); if (lv == 2) g++; else if (lv == 1) y++; else r++; }
        counts.setText(z.isEmpty() ? "" : "🟢 работает: " + g + "   🟡 еле-еле: " + y + "   🔴 не работает: " + r);
        if (fit) map.post(map::fitZones);
    }

    private void askClear() {
        new AlertDialog.Builder(this).setMessage("Удалить все записанные зоны?")
                .setPositiveButton("Удалить", (a, b) -> { Store.clear(this); showZones(false); })
                .setNegativeButton("Отмена", null).show();
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() { refresh(); h.postDelayed(this, 2000); }
    };

    private void refresh() {
        boolean on = TrackService.running;
        btn.setText(on ? "⏹  Остановить" : "▶  Начать проверку");
        btn.setBackground(round(on ? 0xFFD50000 : 0xFF00A152, 29));
        if (on) {
            info.setText(TrackService.status + "  ·  точек: " + TrackService.count + "\nЗоны появятся после остановки");
            counts.setText("");
        } else {
            info.setText("Проверяет, открываются ли .com сайты там, где вы находитесь. Только Дагестан.");
        }
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            try {
                LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
                Location l = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                if (l == null) l = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                if (l != null && Geo.inDagestan(l.getLatitude(), l.getLongitude())) map.setMe(l.getLatitude(), l.getLongitude());
            } catch (SecurityException ignored) {
                // permission was removed
            }
        }
    }

    @Override protected void onResume() { super.onResume(); h.post(tick); }

    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); }

    @Override protected void onDestroy() { map.shutdown(); super.onDestroy(); }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable round(int color, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(r));
        return g;
    }

    private int dp(float v) { return Math.round(v * d); }
}
