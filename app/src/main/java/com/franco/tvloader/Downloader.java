package com.franco.tvloader;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.webkit.MimeTypeMap;
import android.webkit.URLUtil;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Descarga un archivo en segundo plano (sigue aunque salgas de la pantalla). */
public final class Downloader {
    public enum State { RUNNING, DONE, ERROR, CANCELLED }

    public interface Listener {
        void onUpdate(Downloader d);
    }

    public static final String DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 11; TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36";

    private static Downloader current;

    public static synchronized Downloader current() { return current; }

    public static synchronized Downloader start(Context c, String url, String ua, String cookie,
                                                String referer, String suggestedName) {
        if (current != null && current.state == State.RUNNING) current.cancel();
        current = new Downloader(c, url, ua, cookie, referer, suggestedName);
        current.thread.start();
        return current;
    }

    public final String url;
    private final String ua, cookie, referer, suggestedName;
    private final File dir;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Thread thread;

    public volatile State state = State.RUNNING;
    public volatile long done, total = -1, speed;
    public volatile String fileName, error;
    public volatile File file;
    private volatile Listener listener;
    private volatile boolean cancelled;

    private Downloader(Context c, String url, String ua, String cookie, String referer, String suggestedName) {
        this.url = Util.fixShareLinks(url);
        this.ua = ua == null ? DEFAULT_UA : ua;
        this.cookie = cookie;
        this.referer = referer;
        this.suggestedName = suggestedName;
        this.dir = Util.downloadDir(c);
        this.thread = new Thread(this::run, "descarga");
    }

    public void setListener(Listener l) {
        listener = l;
        notifyUi();
    }

    public void cancel() {
        cancelled = true;
        thread.interrupt();
    }

    private void notifyUi() {
        final Listener l = listener;
        if (l != null) main.post(() -> l.onUpdate(this));
    }

    private void run() {
        HttpURLConnection conn = null;
        File part = null;
        try {
            URL u = new URL(url);
            int redirects = 0;
            while (true) {
                conn = (HttpURLConnection) u.openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(20000);
                conn.setReadTimeout(30000);
                conn.setRequestProperty("User-Agent", ua);
                conn.setRequestProperty("Accept", "*/*");
                conn.setRequestProperty("Accept-Encoding", "identity");
                if (cookie != null && !cookie.isEmpty()) conn.setRequestProperty("Cookie", cookie);
                if (referer != null && !referer.isEmpty()) conn.setRequestProperty("Referer", referer);
                int code = conn.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = conn.getHeaderField("Location");
                    conn.disconnect();
                    if (loc == null || ++redirects > 15) throw new Exception("Demasiadas redirecciones");
                    u = new URL(u, loc);
                    continue;
                }
                if (code >= 400) throw new Exception("El servidor respondió con error " + code);
                break;
            }

            fileName = Util.safeName(pickName(conn, u));
            file = Util.uniqueFile(dir, fileName);
            fileName = file.getName();
            part = new File(dir, "." + fileName + ".part");
            total = conn.getContentLength() > 0 ? conn.getContentLengthLong() : -1;
            notifyUi();

            byte[] buf = new byte[64 * 1024];
            long lastUi = 0, lastBytes = 0, lastT = SystemClock.elapsedRealtime();
            try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (cancelled) throw new InterruptedException();
                    out.write(buf, 0, n);
                    done += n;
                    long now = SystemClock.elapsedRealtime();
                    if (now - lastUi > 400) {
                        speed = (done - lastBytes) * 1000 / Math.max(1, now - lastT);
                        lastBytes = done;
                        lastT = now;
                        lastUi = now;
                        notifyUi();
                    }
                }
            }
            if (!part.renameTo(file)) throw new Exception("No se pudo guardar el archivo");
            if (total < 0) total = done;
            state = State.DONE;
        } catch (InterruptedException | java.io.InterruptedIOException e) {
            state = State.CANCELLED;
            if (part != null) part.delete();
        } catch (Exception e) {
            if (cancelled) {
                state = State.CANCELLED;
            } else {
                state = State.ERROR;
                error = friendly(e);
            }
            if (part != null) part.delete();
        } finally {
            if (conn != null) conn.disconnect();
            notifyUi();
        }
    }

    static String friendly(Exception e) {
        if (e instanceof java.net.UnknownHostException)
            return "No se pudo encontrar el servidor. Revisa tu conexión a Internet o que la dirección esté bien escrita.";
        if (e instanceof java.net.SocketTimeoutException)
            return "El servidor tardó demasiado en responder. Inténtalo de nuevo en un momento.";
        if (e instanceof java.net.ConnectException)
            return "No se pudo conectar con el servidor. Puede estar caído o bloqueado en tu red.";
        if (e instanceof javax.net.ssl.SSLException)
            return "El sitio tiene un problema de seguridad (certificado) y no se pudo descargar de forma segura.";
        if (e instanceof java.io.FileNotFoundException)
            return "No se pudo guardar el archivo. Revisa el espacio disponible.";
        String m = e.getMessage();
        if (m != null && m.toLowerCase(Locale.ROOT).contains("no space")) return "No hay espacio suficiente en el dispositivo.";
        return m == null ? "Error desconocido (" + e.getClass().getSimpleName() + ")" : m;
    }

    private String pickName(HttpURLConnection conn, URL finalUrl) {
        String cd = conn.getHeaderField("Content-Disposition");
        String type = conn.getContentType();
        String name = null;
        if (cd != null) {
            Matcher m = Pattern.compile("(?i)filename\\*\\s*=\\s*(?:UTF-8|utf-8)?''([^;]+)").matcher(cd);
            if (m.find()) {
                try { name = URLDecoder.decode(m.group(1).trim(), "UTF-8"); } catch (Exception ignored) { }
            }
            if (name == null) {
                m = Pattern.compile("(?i)filename\\s*=\\s*\"?([^\";]+)\"?").matcher(cd);
                if (m.find()) name = m.group(1).trim();
            }
        }
        if (name == null && suggestedName != null && !suggestedName.isEmpty()
                && !suggestedName.equals("downloadfile.bin")) {
            name = suggestedName;
        }
        if (name == null) {
            String seg = Uri.parse(finalUrl.toString()).getLastPathSegment();
            if (seg != null && !seg.isEmpty()) name = seg;
        }
        if (name == null) name = URLUtil.guessFileName(finalUrl.toString(), cd, type);
        String mime = type == null ? "" : type.split(";")[0].trim().toLowerCase(Locale.ROOT);
        if (Util.extensionOf(name).isEmpty()) {
            if (mime.equals("application/vnd.android.package-archive")) name += ".apk";
            else {
                String ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
                if (ext != null) name += "." + ext;
            }
        } else if (mime.equals("application/vnd.android.package-archive") && !name.toLowerCase(Locale.ROOT).endsWith(".apk")) {
            name += ".apk";
        }
        return name;
    }
}
