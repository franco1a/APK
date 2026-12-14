package com.franco.tvloader;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.concurrent.TimeUnit;

/**
 * Códigos propios creados con el acortador (página docs/index.html, publicada en GitHub Pages).
 * Se guardan en docs/codes.json del repositorio. Todos empiezan por 0, así nunca chocan con los
 * códigos de aftv.news (que son números sin cero inicial).
 */
public final class MyCodes {
    private MyCodes() { }

    static final String REPO = "franco1a/APK";
    static final String BRANCH = "ccr-f7ccd071-sk9k2e";
    static final String PATH = "docs/codes.json";
    static final String API_URL = "https://api.github.com/repos/" + REPO + "/contents/" + PATH + "?ref=" + BRANCH;
    static final String RAW_URL = "https://raw.githubusercontent.com/" + REPO + "/" + BRANCH + "/" + PATH;
    private static final Charset UTF8 = Charset.forName("UTF-8");

    /** Los códigos propios empiezan por 0. */
    static boolean isOwn(String code) {
        return code != null && code.length() >= 4 && code.charAt(0) == '0';
    }

    /** Busca un código en el contenido de codes.json. Paquete-privado para las pruebas. */
    static String find(String json, String code) {
        if (json == null || code == null) return null;
        try {
            JSONObject root = new JSONObject(json);
            JSONObject codes = root.optJSONObject("codes");
            if (codes == null) return null;
            Object v = codes.opt(code);
            String url = null;
            if (v instanceof JSONObject) url = ((JSONObject) v).optString("url", null);
            else if (v instanceof String) url = (String) v;
            if (url == null) return null;
            url = url.trim();
            return url.isEmpty() ? null : url;
        } catch (Exception e) {
            return null;
        }
    }

    static final class Lookup {
        String url;
        String error;
    }

    /** Busca el código: primero en línea (API de GitHub, luego raw), y si no hay red, en la copia guardada. */
    static Lookup lookup(String code, File cacheDir) {
        Lookup r = new Lookup();
        File cache = cacheDir == null ? null : new File(cacheDir, "mycodes.json");
        String fresh = null;
        boolean maybeStale = false;
        Exception last = null;
        try {
            fresh = get(API_URL, "application/vnd.github.raw");
        } catch (Exception e) {
            last = e;
        }
        if (fresh == null || !fresh.contains("\"codes\"")) {
            try {
                fresh = get(RAW_URL + "?t=" + System.currentTimeMillis() / 60000, "*/*");
                maybeStale = true; // raw.githubusercontent.com puede tardar unos minutos en actualizarse
            } catch (Exception e) {
                last = e;
            }
        }
        if (fresh != null) {
            if (cache != null) save(cache, fresh);
            r.url = find(fresh, code);
            if (r.url == null) {
                r.error = "El código " + code + " no existe o fue borrado.\n\nRevisa que esté bien escrito."
                        + (maybeStale ? " Si lo acabas de crear, espera un par de minutos." : "");
            }
            return r;
        }
        String old = cache != null && cache.exists() ? read(cache) : null;
        r.url = find(old, code);
        if (r.url == null) {
            r.error = last == null // GitHub respondió, pero aún no hay lista publicada
                    ? "El código " + code + " no existe o fue borrado.\n\nRevisa que esté bien escrito."
                    : last instanceof java.net.UnknownHostException
                    ? "Sin conexión a Internet, o no se pudo contactar la lista de códigos."
                    : "No se pudo leer la lista de códigos. " + FetchEngine.friendly(last);
        }
        return r;
    }

    private static String get(String url, String accept) throws IOException {
        okhttp3.OkHttpClient c = HttpCore.client().newBuilder()
                .callTimeout(25, TimeUnit.SECONDS).build();
        okhttp3.Request req = new okhttp3.Request.Builder().url(url)
                .header("User-Agent", "TVLoader")
                .header("Accept", accept)
                .header("Cache-Control", "no-cache")
                .build();
        try (okhttp3.Response resp = c.newCall(req).execute()) {
            if (!resp.isSuccessful() || resp.body() == null) return null;
            return resp.body().string();
        }
    }

    private static void save(File f, String s) {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(s.getBytes(UTF8));
        } catch (IOException ignored) { }
    }

    private static String read(File f) {
        try {
            byte[] b = new byte[(int) f.length()];
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                int off = 0;
                while (off < b.length) {
                    int n = in.read(b, off, b.length - off);
                    if (n < 0) break;
                    off += n;
                }
            }
            return new String(b, UTF8);
        } catch (IOException e) {
            return null;
        }
    }
}
