package com.franco.tvloader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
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
        return m.matches() ? m.group(1) : null;
    }

    private static final class Result {
        String url;
        boolean isFile;
        String name;
        String error;
    }

    /** Si el texto es un código lo resuelve y abre el resultado. Devuelve true si se encargó. */
    public static boolean handle(Activity a, String input) {
        String code = codeOf(input);
        if (code == null) return false;
        new Prefs(a).addRecentCode(code);

        AlertDialog dialog = new AlertDialog.Builder(a)
                .setTitle("Código " + code)
                .setMessage("Buscando el enlace…")
                .setNegativeButton("Cancelar", null)
                .create();
        final boolean[] cancelled = {false};
        dialog.setOnDismissListener(d -> cancelled[0] = true);
        dialog.show();

        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            Result r = resolve(code);
            main.post(() -> {
                if (cancelled[0] || a.isFinishing()) return;
                dialog.setOnDismissListener(null);
                dialog.dismiss();
                if (r.error != null) {
                    new AlertDialog.Builder(a).setTitle("Código " + code).setMessage(r.error)
                            .setPositiveButton("Aceptar", null).show();
                    return;
                }
                new Prefs(a).addRecent(r.url);
                if (r.isFile) {
                    a.startActivity(new Intent(a, DownloadActivity.class)
                            .putExtra(DownloadActivity.EXTRA_URL, r.url)
                            .putExtra(DownloadActivity.EXTRA_NAME, r.name));
                } else if (a instanceof BrowserActivity) {
                    ((BrowserActivity) a).load(r.url);
                } else {
                    a.startActivity(new Intent(a, BrowserActivity.class).putExtra(BrowserActivity.EXTRA_URL, r.url));
                }
            });
        }, "codigo").start();
        return true;
    }

    private static boolean isShortener(URL u) {
        String h = u.getHost().toLowerCase(Locale.ROOT);
        return h.equals("aftv.news") || h.endsWith(".aftv.news")
                || h.equals("aftvnews.com") || h.endsWith(".aftvnews.com");
    }

    private static Result resolve(String code) {
        Result r = new Result();
        try {
            URL u = new URL("https://aftv.news/" + code);
            for (int hop = 0; hop < 20; hop++) {
                HttpURLConnection c = (HttpURLConnection) u.openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(15000);
                c.setReadTimeout(20000);
                c.setRequestProperty("User-Agent", Downloader.DEFAULT_UA);
                c.setRequestProperty("Accept", "*/*");
                c.setRequestProperty("Accept-Encoding", "identity");
                int status = c.getResponseCode();

                if (status >= 300 && status < 400) {
                    String loc = c.getHeaderField("Location");
                    c.disconnect();
                    if (loc == null) break;
                    u = new URL(u, loc);
                    continue;
                }
                if (status == 404 || status == 410) {
                    c.disconnect();
                    if (isShortener(u)) { r.error = "Ese código no existe o fue desactivado."; return r; }
                    r.error = "El enlace del código ya no funciona (error " + status + ").";
                    return r;
                }

                String type = c.getContentType() == null ? "" : c.getContentType().toLowerCase(Locale.ROOT);
                String cd = c.getHeaderField("Content-Disposition");
                boolean html = type.startsWith("text/html") || type.startsWith("application/xhtml");
                boolean attachment = cd != null && cd.toLowerCase(Locale.ROOT).contains("attachment");

                if (status < 400 && (!html || attachment)) {
                    c.disconnect(); // es un archivo: lo descargamos con la pantalla de descargas
                    r.url = u.toString();
                    r.isFile = true;
                    r.name = android.webkit.URLUtil.guessFileName(r.url, cd, c.getContentType());
                    return r;
                }

                if (html && isShortener(u)) {
                    // Algunas páginas del acortador redirigen con HTML/JS en vez de cabeceras.
                    String body = readSome(c);
                    c.disconnect();
                    String next = findRedirect(body);
                    if (next != null) {
                        u = new URL(u, next);
                        continue;
                    }
                    r.error = "El código " + code + " no existe o fue desactivado.\n\nRevisa que esté bien escrito.";
                    return r;
                }

                c.disconnect();
                if (status >= 400 && status != 403) {
                    r.error = "El servidor del enlace respondió con error " + status + ".";
                    return r;
                }
                // Es una página web (o el sitio bloquea clientes que no son navegador): la abrimos.
                r.url = u.toString();
                r.isFile = !html && Util.looksLikeFile(r.url);
                return r;
            }
            r.url = u.toString();
            r.isFile = Util.looksLikeFile(r.url);
        } catch (java.net.UnknownHostException e) {
            r.error = "Sin conexión a Internet, o no se pudo contactar el servicio de códigos.";
        } catch (Exception e) {
            r.error = "No se pudo resolver el código: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
        return r;
    }

    private static String readSome(HttpURLConnection c) {
        try {
            InputStream in = c.getResponseCode() >= 400 ? c.getErrorStream() : c.getInputStream();
            if (in == null) return "";
            byte[] buf = new byte[512 * 1024];
            int total = 0, n;
            while (total < buf.length && (n = in.read(buf, total, buf.length - total)) > 0) total += n;
            in.close();
            return new String(buf, 0, total, "UTF-8");
        } catch (Exception e) {
            return "";
        }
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
