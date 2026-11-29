package com.franco.tvloader;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.URLDecoder;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Motor de descargas (Java puro, probado fuera de Android):
 * reintenta ante errores del servidor o cortes, continúa donde se quedó (Range),
 * reconoce páginas de descarga y busca el enlace real, y comprueba que el archivo esté completo
 * y no dañado antes de darlo por bueno.
 */
public final class FetchEngine {
    public interface Progress {
        void onName(String name);

        void onProgress(long done, long total, long bytesPerSecond);

        void onStatus(String status);
    }

    /** Error con un mensaje para la persona. retryable = vale la pena volver a intentar. */
    public static final class FetchException extends IOException {
        public final boolean retryable;
        public final boolean isWebPage;
        /** La página pide verificar que eres una persona: hay que abrirla en el navegador. */
        public boolean needsHuman;
        /** Dirección de la página que hay que abrir en el navegador. */
        public String pageUrl;

        FetchException(String msg, boolean retryable, boolean isWebPage) {
            super(msg);
            this.retryable = retryable;
            this.isWebPage = isWebPage;
        }
    }

    public static final class CancelledException extends IOException { }

    static final int MAX_ATTEMPTS = 7;
    private static final int MAX_PAGE_HOPS = 4;
    private static final Pattern CD_STAR = Pattern.compile("(?i)filename\\*\\s*=\\s*(?:UTF-8|utf-8)?''([^;]+)");
    private static final Pattern CD_PLAIN = Pattern.compile("(?i)filename\\s*=\\s*\"?([^\";]+)\"?");
    private static final Pattern CONTENT_RANGE = Pattern.compile("bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)");

    private final OkHttpClient client;
    /** Espera base entre reintentos (las pruebas la acortan). */
    long baseDelayMs = 1500;
    private volatile boolean cancelled;
    private volatile Call call;

    public FetchEngine(OkHttpClient client) {
        this.client = client;
    }

    public void cancel() {
        cancelled = true;
        Call c = call;
        if (c != null) c.cancel();
    }

    /**
     * Descarga url a una carpeta. Devuelve el archivo final ya completo y comprobado.
     */
    public File download(String url, String ua, String cookie, String referer, String nameHint,
                         File dir, Progress p) throws IOException {
        String target = url;
        String name = null;
        File part = null;
        int pageHops = 0;
        IOException last = null;

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            checkCancel();
            if (attempt > 1) {
                long wait = Math.min(baseDelayMs << (attempt - 2), 20000L);
                p.onStatus("Reintentando (" + attempt + " de " + MAX_ATTEMPTS + ")…  " + (last != null ? last.getMessage() : ""));
                sleep(wait);
                checkCancel();
            }
            long have = part != null && part.exists() ? part.length() : 0;
            Request.Builder rb = new Request.Builder().url(target)
                    .header("User-Agent", ua != null ? ua : HttpCore.UA)
                    .header("Accept", "*/*")
                    .header("Accept-Language", "es,en;q=0.8");
            if (cookie != null && !cookie.isEmpty() && target.equals(url)) rb.header("Cookie", cookie);
            if (referer != null && !referer.isEmpty()) rb.header("Referer", referer);
            if (have > 0) rb.header("Range", "bytes=" + have + "-");

            Response r = null;
            try {
                call = client.newCall(rb.build());
                r = call.execute();
                int code = r.code();
                if (code == 416 && have > 0) {          // el servidor no acepta continuar: empezar de cero
                    part.delete();
                    attempt--;
                    continue;
                }
                if (code == 408 || code == 425 || code == 429 || code >= 500) {
                    throw new FetchException("El servidor está ocupado o falló temporalmente (error " + code + ").", true, false);
                }
                if (code == 401 || code == 403) {
                    // Algunos servidores rechazan a la primera; tras dos intentos se considera definitivo
                    throw new FetchException("El servidor no permite descargar este archivo (error " + code
                            + "). Puede que el enlace haya caducado o requiera iniciar sesión.", attempt < 3, false);
                }
                if (code == 404 || code == 410) {
                    throw new FetchException("El archivo ya no existe en el servidor (error " + code + ").", false, false);
                }
                if (code >= 400) throw new FetchException("El servidor respondió con error " + code + ".", true, false);

                ResponseBody body = r.body();
                if (body == null) throw new FetchException("Respuesta vacía del servidor.", true, false);
                MediaType type = body.contentType();
                String finalUrl = r.request().url().toString();

                // ¿Es una página web en lugar del archivo?
                if (isHtml(type) && !wantsHtml(nameHint, url)) {
                    String html = readLimited(body.byteStream(), 3 * 1024 * 1024);
                    String next = LinkExtractor.find(html, finalUrl);
                    if (LinkExtractor.isChallenge(html) && (next == null || pageHops > 0)) {
                        FetchException fe = new FetchException("El sitio pide comprobar que eres una persona. "
                                + "Se abrirá en el navegador: complétalo y pulsa Descargar, y TVLoader bajará el archivo.", false, true);
                        fe.needsHuman = true;
                        fe.pageUrl = url;
                        throw fe;
                    }
                    if (next != null && pageHops < MAX_PAGE_HOPS && !next.equals(target)) {
                        pageHops++;
                        p.onStatus("Abriendo la página de descarga…");
                        referer = finalUrl;
                        target = next;
                        if (part != null) part.delete();
                        attempt--;
                        continue;
                    }
                    FetchException fe = new FetchException("El enlace abre una página web, no un archivo. "
                            + "Ábrela en el navegador y pulsa allí el botón de descarga.", false, true);
                    fe.pageUrl = url;
                    throw fe;
                }

                if (name == null) {
                    name = safeName(pickName(r.header("Content-Disposition"), nameHint, finalUrl, type));
                    p.onName(name);
                    part = new File(dir, "." + name + ".part");
                    if (have == 0 && part.exists()) part.delete();
                }

                long start = 0, total = -1;
                if (code == 206) {
                    Matcher cr = CONTENT_RANGE.matcher(String.valueOf(r.header("Content-Range")));
                    if (cr.find()) {
                        start = Long.parseLong(cr.group(1));
                        if (!"*".equals(cr.group(3))) total = Long.parseLong(cr.group(3));
                    } else {
                        start = have;
                    }
                    if (start != have) {             // no coincide con lo que tenemos: empezar de cero
                        part.delete();
                        start = 0;
                    }
                } else if (have > 0) {
                    part.delete();                   // el servidor ignoró "continuar": vuelve a empezar
                }
                if (total < 0 && body.contentLength() > 0) total = start + body.contentLength();
                if (start > 0) p.onStatus("Continuando la descarga donde se quedó…");
                else p.onStatus(null);

                long done = copy(body.byteStream(), part, start > 0, start, total, p);
                if (total > 0 && done < total) {
                    throw new FetchException("La conexión se cortó antes de terminar (" + percent(done, total) + "%).", true, false);
                }
                p.onStatus("Comprobando el archivo…");
                String problem = validate(part, name);
                if (problem != null) {
                    part.delete();
                    throw new FetchException(problem, true, false);
                }
                File out = uniqueFile(dir, name);
                if (!part.renameTo(out)) throw new FetchException("No se pudo guardar el archivo.", false, false);
                p.onStatus(null);
                return out;
            } catch (CancelledException e) {
                throw e;
            } catch (FetchException e) {
                if (cancelled) throw new CancelledException();
                last = e;
                if (!e.retryable) throw e;
            } catch (IOException e) {
                if (cancelled) throw new CancelledException();
                last = new FetchException(friendly(e), true, false);
            } finally {
                if (r != null) r.close();
            }
        }
        throw last != null ? last : new FetchException("No se pudo descargar.", false, false);
    }

    // ---------- piezas ----------

    private long copy(InputStream in, File part, boolean append, long start, long total, Progress p) throws IOException {
        byte[] buf = new byte[64 * 1024];
        long done = start;
        long lastUi = 0, lastBytes = done, lastT = System.currentTimeMillis();
        try (InputStream i = in; OutputStream out = new FileOutputStream(part, append)) {
            int n;
            while ((n = i.read(buf)) != -1) {
                checkCancel();
                out.write(buf, 0, n);
                done += n;
                long now = System.currentTimeMillis();
                if (now - lastUi > 400) {
                    long speed = (done - lastBytes) * 1000 / Math.max(1, now - lastT);
                    lastBytes = done;
                    lastT = now;
                    lastUi = now;
                    p.onProgress(done, total, speed);
                }
            }
        } catch (InterruptedIOException e) {
            if (cancelled) throw new CancelledException();
            throw e;
        }
        p.onProgress(done, total < 0 ? done : total, 0);
        return done;
    }

    /** Devuelve un mensaje si el archivo está dañado, o null si está bien. */
    static String validate(File f, String name) throws IOException {
        if (f.length() == 0) return "El servidor envió un archivo vacío.";
        String ext = ext(name);
        byte[] head = new byte[512];
        int n;
        try (InputStream in = new FileInputStream(f)) {
            n = in.read(head);
        }
        String start = new String(head, 0, Math.max(n, 0), "ISO-8859-1").trim().toLowerCase(Locale.ROOT);
        boolean looksHtml = start.startsWith("<!doctype html") || start.startsWith("<html") || start.startsWith("<head");
        switch (ext) {
            case "apk": case "apks": case "xapk": case "zip": case "jar": case "obb":
                if (n < 4 || head[0] != 'P' || head[1] != 'K') {
                    return looksHtml ? "El servidor envió una página web en lugar del archivo."
                            : "El archivo descargado está dañado (no es un " + ext.toUpperCase(Locale.ROOT) + " válido).";
                }
                if (!zipEndOk(f)) return "El archivo descargado está incompleto o dañado.";
                return null;
            case "rar":
                return n >= 4 && head[0] == 'R' && head[1] == 'a' && head[2] == 'r' ? null : "El archivo RAR descargado está dañado.";
            case "7z":
                return n >= 2 && head[0] == '7' && head[1] == 'z' ? null : "El archivo 7z descargado está dañado.";
            case "html": case "htm": case "txt": case "json": case "xml": case "m3u": case "m3u8":
                return null;
            default:
                return looksHtml ? "El servidor envió una página web en lugar del archivo." : null;
        }
    }

    /** Un ZIP/APK completo termina con el registro "fin del directorio central" (PK\5\6). */
    private static boolean zipEndOk(File f) throws IOException {
        long len = f.length();
        int window = (int) Math.min(len, 66 * 1024);
        byte[] tail = new byte[window];
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            raf.seek(len - window);
            raf.readFully(tail);
        }
        for (int i = window - 22; i >= 0; i--) {
            if (tail[i] == 'P' && tail[i + 1] == 'K' && tail[i + 2] == 5 && tail[i + 3] == 6) return true;
        }
        return false;
    }

    static boolean isHtml(MediaType t) {
        if (t == null) return false;
        String s = (t.type() + "/" + t.subtype()).toLowerCase(Locale.ROOT);
        return s.equals("text/html") || s.equals("application/xhtml+xml");
    }

    private static boolean wantsHtml(String nameHint, String url) {
        String e = ext(nameHint != null ? nameHint : lastSegment(url));
        return e.equals("html") || e.equals("htm");
    }

    static String pickName(String cd, String hint, String finalUrl, MediaType type) {
        String name = null;
        if (cd != null) {
            Matcher m = CD_STAR.matcher(cd);
            if (m.find()) name = decode(m.group(1).trim());
            if (name == null || name.isEmpty()) {
                m = CD_PLAIN.matcher(cd);
                if (m.find()) name = m.group(1).trim();
            }
        }
        boolean hintOk = hint != null && !hint.isEmpty() && !hint.equals("downloadfile.bin");
        if ((name == null || name.isEmpty()) && hintOk && !ext(hint).isEmpty()) name = hint;
        if (name == null || name.isEmpty()) {
            String seg = decode(lastSegment(finalUrl));
            if (seg != null && !ext(seg).isEmpty()) name = seg;
            else if (hintOk) name = hint;
            else if (seg != null && !seg.isEmpty()) name = seg;
        }
        if (name == null || name.isEmpty()) name = "descarga";
        String mime = type == null ? "" : (type.type() + "/" + type.subtype()).toLowerCase(Locale.ROOT);
        String fromMime = extForMime(mime);
        if (ext(name).isEmpty() && fromMime != null) name += "." + fromMime;
        else if ("apk".equals(fromMime) && !ext(name).equals("apk")) name += ".apk";
        return name;
    }

    static String extForMime(String mime) {
        switch (mime) {
            case "application/vnd.android.package-archive": return "apk";
            case "application/zip": case "application/x-zip-compressed": return "zip";
            case "application/x-rar-compressed": case "application/vnd.rar": return "rar";
            case "application/x-7z-compressed": return "7z";
            case "application/pdf": return "pdf";
            case "video/mp4": return "mp4";
            case "video/x-matroska": return "mkv";
            case "audio/mpeg": return "mp3";
            case "image/jpeg": return "jpg";
            case "image/png": return "png";
            case "text/plain": return "txt";
            default: return null;
        }
    }

    static String lastSegment(String url) {
        if (url == null) return "";
        String u = url;
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        int h = u.indexOf('#');
        if (h >= 0) u = u.substring(0, h);
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        int s = u.lastIndexOf('/');
        return s >= 0 ? u.substring(s + 1) : u;
    }

    static String ext(String name) {
        if (name == null) return "";
        int i = name.lastIndexOf('.');
        return i < 0 || i == name.length() - 1 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    static String safeName(String name) {
        if (name == null) name = "";
        name = name.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1f]", "_").trim();
        while (name.startsWith(".")) name = name.substring(1);
        if (name.isEmpty()) name = "descarga";
        if (name.length() > 150) {
            String e = ext(name);
            name = name.substring(0, 140) + (e.isEmpty() ? "" : "." + e);
        }
        return name;
    }

    static File uniqueFile(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        String e = ext(name);
        String base = e.isEmpty() ? name : name.substring(0, name.length() - e.length() - 1);
        for (int i = 1; i < 1000; i++) {
            f = new File(dir, base + " (" + i + ")" + (e.isEmpty() ? "" : "." + e));
            if (!f.exists()) return f;
        }
        return new File(dir, System.currentTimeMillis() + "_" + name);
    }

    private static String decode(String s) {
        try {
            return URLDecoder.decode(s.replace("+", "%2B"), "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    private static String readLimited(InputStream in, int max) throws IOException {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        int n, total = 0;
        try (InputStream i = in) {
            while (total < max && (n = i.read(buf)) > 0) {
                b.write(buf, 0, n);
                total += n;
            }
        }
        return b.toString("UTF-8");
    }

    private static int percent(long done, long total) {
        return (int) (done * 100 / Math.max(1, total));
    }

    private void checkCancel() throws CancelledException {
        if (cancelled || Thread.currentThread().isInterrupted()) throw new CancelledException();
    }

    private void sleep(long ms) throws CancelledException {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            checkCancel();
            try {
                Thread.sleep(Math.min(250, end - System.currentTimeMillis() + 1));
            } catch (InterruptedException e) {
                throw new CancelledException();
            }
        }
    }

    static String friendly(Exception e) {
        if (e instanceof java.net.UnknownHostException)
            return "No se pudo encontrar el servidor. Revisa tu conexión a Internet o que la dirección esté bien escrita.";
        if (e instanceof java.net.SocketTimeoutException)
            return "El servidor tardó demasiado en responder.";
        if (e instanceof java.net.ConnectException)
            return "No se pudo conectar con el servidor.";
        if (e instanceof javax.net.ssl.SSLException)
            return "Problema de seguridad (certificado) al conectar con el sitio.";
        String m = e.getMessage();
        if (m != null && m.toLowerCase(Locale.ROOT).contains("no space")) return "No hay espacio suficiente en el dispositivo.";
        if (m != null && m.toLowerCase(Locale.ROOT).contains("unexpected end of stream")) return "La conexión se cortó.";
        return m == null ? "Error de conexión (" + e.getClass().getSimpleName() + ")" : m;
    }
}
