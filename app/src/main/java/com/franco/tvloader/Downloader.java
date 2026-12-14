package com.franco.tvloader;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.util.Locale;

/** Una descarga en segundo plano (sigue aunque salgas de la pantalla). */
public final class Downloader {
    public enum State { RUNNING, DONE, ERROR, CANCELLED }

    public interface Listener {
        void onUpdate(Downloader d);
    }

    public static final String DEFAULT_UA = HttpCore.UA;

    private static Downloader current;

    public static synchronized Downloader current() { return current; }

    public static synchronized Downloader start(Context c, String url, String ua, String cookie,
                                                String referer, String suggestedName) {
        if (current != null && current.state == State.RUNNING) current.cancel();
        current = new Downloader(c, url, ua, cookie, referer, suggestedName);
        current.thread.start();
        DownloadService.start(c);
        return current;
    }

    public final String url;
    private final String ua, cookie, referer, suggestedName;
    private final File dir;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Thread thread;
    private final FetchEngine engine = new FetchEngine(HttpCore.client());

    public volatile State state = State.RUNNING;
    public volatile long done, total = -1, speed;
    public volatile String fileName, error, status;
    /** El enlace era una página web sin enlace de descarga reconocible. */
    public volatile boolean isWebPage, needsHuman;
    public volatile File file;
    /** Nombre y versión de la app si es un APK (se lee aquí, fuera del hilo de la pantalla). */
    public volatile String apkLabel;
    private final Context app;
    private volatile Listener listener;

    private Downloader(Context c, String url, String ua, String cookie, String referer, String suggestedName) {
        this.url = Util.fixShareLinks(url);
        this.ua = ua;
        this.cookie = cookie;
        this.referer = referer;
        this.suggestedName = suggestedName;
        this.dir = Util.downloadDir(c);
        this.app = c.getApplicationContext();
        this.thread = new Thread(this::run, "descarga");
    }

    public void setListener(Listener l) {
        listener = l;
        notifyUi();
    }

    public void cancel() {
        engine.cancel();
        thread.interrupt();
    }

    private void notifyUi() {
        final Listener l = listener;
        if (l != null) main.post(() -> l.onUpdate(this));
        DownloadService.update(this);
    }

    private void run() {
        try {
            file = engine.download(url, ua, cookie, referer, suggestedName, dir, new FetchEngine.Progress() {
                @Override public void onName(String name) {
                    fileName = name;
                    notifyUi();
                }

                @Override public void onProgress(long d, long t, long s) {
                    done = d;
                    total = t;
                    speed = s;
                    notifyUi();
                }

                @Override public void onStatus(String st) {
                    android.util.Log.i("TVLoader", "estado: " + st + " (" + done + "/" + total + ")");
                    status = st;
                    notifyUi();
                }
            });
            fileName = file.getName();
            if (total < 0) total = file.length();
            if (Util.isApk(file)) readApkLabel(file);
            status = null;
            state = State.DONE;
            android.util.Log.i("TVLoader", "descarga lista: " + file + " " + file.length());
        } catch (FetchEngine.CancelledException e) {
            state = State.CANCELLED;
        } catch (FetchEngine.FetchException e) {
            isWebPage = e.isWebPage;
            needsHuman = e.needsHuman;
            error = e.getMessage();
            state = State.ERROR;
        } catch (Exception e) {
            android.util.Log.w("TVLoader", "descarga falló", e);
            error = friendly(e);
            state = State.ERROR;
        } catch (Throwable t) {               // p. ej. memoria agotada: nunca dejar la descarga "colgada"
            android.util.Log.e("TVLoader", "descarga falló", t);
            error = "No se pudo terminar la descarga (" + t.getClass().getSimpleName() + ").";
            state = State.ERROR;
        } finally {
            notifyUi();
        }
    }

    /** Lee nombre y versión del APK sin bloquear: si tarda más de 5 s, se sigue sin ellos. */
    private void readApkLabel(File f) {
        final long t0 = System.currentTimeMillis();
        Thread t = new Thread(() -> {
            try {
                apkLabel = Installer.info(app, f).label;
            } catch (Throwable ignored) { }
        }, "apk-info");
        t.setDaemon(true);
        t.start();
        try {
            t.join(5000);
        } catch (InterruptedException ignored) { }
        android.util.Log.i("TVLoader", "apkLabel " + apkLabel + " en " + (System.currentTimeMillis() - t0) + " ms");
    }

    static String friendly(Exception e) {
        return FetchEngine.friendly(e);
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "%s %s %d/%d", state, fileName, done, total);
    }
}
