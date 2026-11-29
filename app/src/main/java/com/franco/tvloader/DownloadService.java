package com.franco.tvloader;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;

/**
 * Servicio en primer plano mientras hay una descarga: evita que Android cierre la app
 * (y corte la descarga) si la persona cambia de app o apaga la pantalla.
 */
public class DownloadService extends Service {
    private static final String CHANNEL = "descargas";
    private static final int ID = 42;
    private static volatile DownloadService running;
    private static long lastUpdate;

    static void start(Context c) {
        try {
            Intent i = new Intent(c, DownloadService.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Exception ignored) {
            // si el sistema no lo permite, la descarga sigue igualmente mientras la app esté abierta
        }
    }

    static void update(Downloader d) {
        DownloadService s = running;
        if (s == null) return;
        if (d.state != Downloader.State.RUNNING) {
            s.stopForegroundCompat();
            s.stopSelf();
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (now - lastUpdate < 1000) return;
        lastUpdate = now;
        NotificationManager nm = (NotificationManager) s.getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(ID, s.build(d));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        running = this;
        Downloader d = Downloader.current();
        Notification n = build(d);
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(ID, n);
        } catch (Exception e) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (d == null || d.state != Downloader.State.RUNNING) {
            stopForegroundCompat();
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @SuppressWarnings("deprecation")
    private Notification build(Downloader d) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Descargas", NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
        }
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_download).setOngoing(true).setOnlyAlertOnce(true)
                .setContentTitle(d != null && d.fileName != null ? d.fileName : "Descargando…");
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int pf = Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0;
        b.setContentIntent(PendingIntent.getActivity(this, 0, open, pf));
        if (d != null && d.total > 0) {
            int pct = (int) (d.done * 100 / d.total);
            b.setProgress(100, pct, false).setContentText(pct + "%  ·  " + Util.size(d.done) + " de " + Util.size(d.total));
        } else {
            b.setProgress(0, 0, true).setContentText(d != null ? Util.size(d.done) : "");
        }
        return b.build();
    }

    @SuppressWarnings("deprecation")
    private void stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
        else stopForeground(true);
    }

    @Override
    public void onDestroy() {
        if (running == this) running = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
