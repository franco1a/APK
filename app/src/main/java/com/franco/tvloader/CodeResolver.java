package com.franco.tvloader;

import android.os.Handler;
import android.os.Looper;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Convierte un código numérico (los mismos que se usan en Downloader, servidos por el
 * acortador público aftv.news) en su dirección real, y decide si descargar o navegar.
 */
public final class CodeResolver {
    private CodeResolver() { }

    private static final Pattern CODE = Pattern.compile("^\\s*(?:(?:https?://)?(?:www\\.|go\\.)?(?:aftv\\.news|aftvnews\\.com)/)?(\\d{3,10})\\s*/?$",
            Pattern.CASE_INSENSITIVE);
    /** Enlace corto de nuestro propio acortador: franco1a.github.io/APK/?c=01234 */
    private static final Pattern OWN_LINK = Pattern.compile(
            "^\\s*(?:https?://)?franco1a\\.github\\.io/APK/?(?:index\\.html)?\\?c=(\\d{3,10})\\s*$",
            Pattern.CASE_INSENSITIVE);
    /** Página intermedia del acortador: "Redirecting <span id=countdown>…</span> to: <a href="URL">". */
    private static final Pattern SHORTENER_TARGET = Pattern.compile(
            "Redirecting\\s*<span[^>]*id=[\"']?countdown[^>]*>.*?</span>\\s*to:\\s*<a[^>]+href\\s*=\\s*[\"']([^\"']+)[\"']",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern NOSCRIPT_TARGET = Pattern.compile(
            "id=[\"']?redirect_noscript.*?<a[^>]+href\\s*=\\s*[\"'](https?://[^\"']+)[\"']",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern META_REFRESH = Pattern.compile(
            "<meta[^>]+http-equiv\\s*=\\s*[\"']?refresh[\"']?[^>]*content\\s*=\\s*[\"']?\\s*\\d+\\s*;\\s*url\\s*=\\s*['\"]?([^\"'>\\s]+)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern JS_REDIRECT = Pattern.compile(
            "(?:window\\.|document\\.)?location(?:\\.href)?\\s*=(?!=)\\s*[\"']([^\"']+)[\"']|location\\.replace\\(\\s*[\"']([^\"']+)[\"']",
            Pattern.CASE_INSENSITIVE);

    /** Devuelve el código si el texto es un código (o un enlace aftv.news/código), o null. */
    public static String codeOf(String input) {
        if (input == null) return null;
        Matcher m = CODE.matcher(input);
        if (m.matches()) return m.group(1);
        m = OWN_LINK.matcher(input);
        return m.matches() ? m.group(1) : null;
    }

    private static final class Result {
        String url;
        boolean isFile;
        String name;
        String error;
    }

    /** Si el texto es un código lo resuelve y abre el resultado dentro de la app. */
    static boolean handle(MainActivity a, String input) {
        String code = codeOf(input);
        if (code == null) return false;
        a.prefs.addRecentCode(code);
        final Object token = new Object();
        a.sheet.open(R.drawable.ic_dialpad, Ui.ACCENT, "Código " + code, "Buscando a dónde apunta este código…")
                .owner(token)
                .progress(true, 0)
                .buttons(false, new Sheet.Btn("Cancelar", R.drawable.ic_close, Sheet.NORMAL, null));

        Handler main = new Handler(Looper.getMainLooper());
        final java.io.File dir = a.getFilesDir();
        new Thread(() -> {
            Result r = resolve(code, dir);
            main.post(() -> {
                if (a.isFinishing() || !a.sheet.isOwnedBy(token)) return; // cancelado
                if (r.error != null) {
                    a.sheet.open(R.drawable.ic_error, Ui.DANGER, "Código " + code, r.error)
                            .buttons(false, new Sheet.Btn("Entendido", R.drawable.ic_check, Sheet.PRIMARY, null));
                    return;
                }
                a.sheet.dismiss();
                a.codeResolved();
                a.prefs.addRecent(r.url);
                if (r.isFile) a.downloads.start(r.url, null, null, null, r.name);
                else a.openBrowser(r.url);
            });
        }, "codigo").start();
        return true;
    }

    private static boolean isShortener(String host) {
        String h = host.toLowerCase(Locale.ROOT);
        return h.equals("aftv.news") || h.endsWith(".aftv.news")
                || h.equals("aftvnews.com") || h.endsWith(".aftvnews.com");
    }

    private static Result resolve(String code, java.io.File dir) {
        if (!MyCodes.isOwn(code)) return follow("https://aftv.news/" + code, code);
        // Código propio (empieza por 0): se busca en nuestra lista de docs/codes.json
        MyCodes.Lookup l = MyCodes.lookup(code, dir);
        if (l.error != null) {
            Result r = new Result();
            r.error = l.error;
            return r;
        }
        String target = Util.normalize(l.url);
        if (target == null || okhttp3.HttpUrl.parse(target) == null) {
            Result r = new Result();
            r.error = "El código " + code + " tiene un enlace que no es válido:\n" + l.url;
            return r;
        }
        return follow(target, code);
    }

    private static Result follow(String start, String code) {
        Result r = new Result();
        okhttp3.OkHttpClient client = HttpCore.noRedirects();
        try {
            okhttp3.HttpUrl u = okhttp3.HttpUrl.get(start);
            for (int hop = 0; hop < 20; hop++) {
                okhttp3.Request req = new okhttp3.Request.Builder().url(u)
                        .header("User-Agent", HttpCore.UA).header("Accept", "*/*").build();
                try (okhttp3.Response resp = client.newCall(req).execute()) {
                    int status = resp.code();
                    if (status >= 300 && status < 400) {
                        String loc = resp.header("Location");
                        okhttp3.HttpUrl next = loc == null ? null : u.resolve(loc);
                        if (next == null) break;
                        u = next;
                        continue;
                    }
                    boolean shortener = isShortener(u.host());
                    if (status == 404 || status == 410) {
                        r.error = shortener ? "Ese código no existe o fue desactivado."
                                : "El enlace del código ya no funciona (error " + status + ").";
                        return r;
                    }
                    okhttp3.ResponseBody body = resp.body();
                    okhttp3.MediaType type = body == null ? null : body.contentType();
                    String cd = resp.header("Content-Disposition");
                    boolean html = FetchEngine.isHtml(type);
                    boolean attachment = cd != null && cd.toLowerCase(Locale.ROOT).contains("attachment");
                    if (status < 400 && (!html || attachment)) {
                        r.url = u.toString();
                        r.isFile = true;
                        r.name = FetchEngine.pickName(cd, null, r.url, type);
                        return r;
                    }
                    if (html && shortener) {
                        String next = findRedirect(body == null ? "" : body.string());
                        if (next != null) {
                            okhttp3.HttpUrl nu = u.resolve(next);
                            if (nu != null) { u = nu; continue; }
                        }
                        r.error = "El código " + code + " no existe o fue desactivado.\n\nRevisa que esté bien escrito.";
                        return r;
                    }
                    if (status >= 400 && status != 403) {
                        r.error = "El servidor del enlace respondió con error " + status + ".";
                        return r;
                    }
                    r.url = u.toString();
                    // Páginas de descarga conocidas (MediaFire, Drive…) van al motor de descargas,
                    // que sabe sacar el archivo real de la página.
                    r.isFile = Util.looksLikeFile(r.url);
                    return r;
                }
            }
            r.url = u.toString();
            r.isFile = Util.looksLikeFile(r.url);
        } catch (java.net.UnknownHostException e) {
            r.error = "Sin conexión a Internet, o no se pudo contactar el servicio de códigos.";
        } catch (Exception e) {
            r.error = FetchEngine.friendly(e);
        }
        return r;
    }

    /** Busca a dónde apunta una página de redirección. Paquete-privado para poder probarlo. */
    static String findRedirect(String html) {
        if (html == null) return null;
        Matcher m = SHORTENER_TARGET.matcher(html);
        if (m.find()) return unescape(m.group(1));
        m = NOSCRIPT_TARGET.matcher(html);
        if (m.find()) return unescape(m.group(1));
        m = META_REFRESH.matcher(html);
        if (m.find()) return unescape(m.group(1));
        m = JS_REDIRECT.matcher(html);
        while (m.find()) {
            String t = m.group(1) != null ? m.group(1) : m.group(2);
            if (t != null && !t.isEmpty() && !t.startsWith("#") && !t.startsWith("javascript:")) return unescape(t);
        }
        return null;
    }

    private static String unescape(String s) {
        return s.trim().replace("&amp;", "&").replace("&#038;", "&").replace("&#38;", "&")
                .replace("&quot;", "\"").replace("&#039;", "'").replace("\\/", "/");
    }
}
