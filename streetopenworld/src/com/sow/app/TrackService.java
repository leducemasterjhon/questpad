package com.sow.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

/** Background tracking: every 20 s takes the GPS position and checks .com sites. */
public final class TrackService extends Service {
    static volatile boolean running;
    static volatile int count;
    static volatile int lastLevel = -1;
    static volatile String status = "";

    private static final long PERIOD_MS = 20000;
    private static final String CH = "track";

    private LocationManager lm;
    private volatile Location last;
    private HandlerThread thread;
    private Handler work;
    private PowerManager.WakeLock lock;

    private final LocationListener listener = new LocationListener() {
        @Override public void onLocationChanged(Location l) {
            Location p = last;
            if (p == null || l.getAccuracy() <= p.getAccuracy() + 20 || l.getTime() - p.getTime() > 30000) last = l;
        }
        @Override public void onStatusChanged(String s, int i, Bundle b) {}
        @Override public void onProviderEnabled(String s) {}
        @Override public void onProviderDisabled(String s) {}
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null)
            nm.createNotificationChannel(new NotificationChannel(CH, "Запись зон", NotificationManager.IMPORTANCE_LOW));
        Notification n = notification("Идёт проверка .com сайтов…");
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        else startForeground(1, n);

        lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        try {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER))
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5000, 10, listener, Looper.getMainLooper());
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 10000, 20, listener, Looper.getMainLooper());
        } catch (SecurityException e) {
            status = "Нет доступа к GPS";
            stopSelf();
            return;
        }
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sow:track");
        lock.acquire(12 * 60 * 60 * 1000L);

        running = true;
        count = 0;
        status = "Ищу GPS…";
        thread = new HandlerThread("probe");
        thread.start();
        work = new Handler(thread.getLooper());
        work.post(tick);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            Location l = last;
            if (l == null || System.currentTimeMillis() - l.getTime() > 120000) {
                status = "Ищу GPS…";
            } else if (!Geo.inDagestan(l.getLatitude(), l.getLongitude())) {
                status = "Вы вне Дагестана — запись на паузе";
            } else {
                int lv = Probe.check();
                if (!running) return;
                Store.add(TrackService.this, l.getLatitude(), l.getLongitude(), lv);
                count++;
                lastLevel = lv;
                status = lv == 2 ? "🟢 .com работает" : lv == 1 ? "🟡 .com еле работает" : "🔴 .com не открывается";
            }
            update(status + " · точек: " + count);
            work.postDelayed(this, PERIOD_MS);
        }
    };

    private void update(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(1, notification(text));
    }

    private Notification notification(String text) {
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : legacy();
        return b.setSmallIcon(android.R.drawable.ic_menu_mylocation).setContentTitle("StreetOpenWorld")
                .setContentText(text).setOngoing(true).setContentIntent(pi).build();
    }

    @SuppressWarnings("deprecation")
    private Notification.Builder legacy() { return new Notification.Builder(this); }

    @Override public void onDestroy() {
        running = false;
        if (lm != null) lm.removeUpdates(listener);
        if (thread != null) thread.quitSafely();
        if (lock != null && lock.isHeld()) lock.release();
        status = "Остановлено";
        super.onDestroy();
    }
}
