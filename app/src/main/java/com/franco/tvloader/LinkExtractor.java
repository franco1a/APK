package com.franco.tvloader;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.HttpUrl;

/**
 * Cuando un enlace lleva a una página de descarga (MediaFire, Google Drive, páginas con
 * "si la descarga no empieza, pulsa aquí"…) busca dentro el enlace real del archivo.
 */
public final class LinkExtractor {
    private LinkExtractor() { }

    static final String[] FILE_EXT = {
            "apk", "apks", "xapk", "zip", "rar", "7z", "tar", "gz", "obb", "bin", "img", "iso",
            "mp4", "mkv", "avi", "mov", "webm", "mp3", "m4a", "flac", "wav", "ogg",
            "pdf", "exe", "dmg", "deb", "jar"
    };

    private static final Pattern MF_BUTTON_ID = Pattern.compile("\\bid\\s*=\\s*[\"']downloadButton[\"']",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CHALLENGE = Pattern.compile(
            "g-recaptcha|grecaptcha|mfRecaptcha|form_captcha\"|hcaptcha\\.com/1/api|cf-chl-|challenge-platform|<title>\\s*Just a moment",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR_SCRAMBLED = Pattern.compile("data-scrambled-url\\s*=\\s*[\"']([^\"']+)[\"']",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR_HREF = Pattern.compile("\\bhref\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern MF_DIRECT = Pattern.compile("[\"'](https?://download\\d*\\.mediafire\\.com/[^\"'\\s]+)[\"']",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MF_REPAIR = Pattern.compile(
            "[\"'](https?://www\\.mediafire\\.com/download_repair\\.php\\?[^\"']+origin=click_button)[\"']",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DRIVE_FORM = Pattern.compile(
            "<form\\b[^>]*\\bid\\s*=\\s*[\"']download-form[\"'][^>]*\\baction\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>(.*?)</form>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern DRIVE_FORM2 = Pattern.compile(
            "<form\\b[^>]*\\baction\\s*=\\s*[\"']([^\"']*drive\\.usercontent\\.google\\.com/download[^\"']*)[\"'][^>]*>(.*?)</form>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern HIDDEN_INPUT = Pattern.compile("<input\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR_NAME = Pattern.compile("\\bname\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR_VALUE = Pattern.compile("\\bvalue\\s*=\\s*[\"']([^\"']*)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern META_REFRESH = Pattern.compile(
            "<meta[^>]+http-equiv\\s*=\\s*[\"']?refresh[\"']?[^>]*content\\s*=\\s*[\"']?\\s*\\d+\\s*;\\s*url\\s*=\\s*['\"]?([^\"'>\\s]+)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ANCHOR = Pattern.compile("<a\\b([^>]*)>(.*?)</a>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** Devuelve el enlace directo encontrado en la página, o null. */
    public static String find(String html, String pageUrl) {
        if (html == null || html.isEmpty()) return null;
        HttpUrl base = HttpUrl.parse(pageUrl);
        String host = base == null ? "" : base.host().toLowerCase(Locale.ROOT);

        // MediaFire: botón "Download" (puede haber varios; a veces con la dirección en base64).
        // Se toma la etiqueta completa que rodea a id="downloadButton", sea cual sea su forma.
        Matcher m = MF_BUTTON_ID.matcher(html);
        while (m.find()) {
            String tag = enclosingTag(html, m.start());
            if (tag == null) continue;
            Matcher sc = ATTR_SCRAMBLED.matcher(tag);
            if (sc.find()) {
                String decoded = decodeBase64(sc.group(1));
                if (decoded != null && decoded.startsWith("http")) return decoded;
            }
            Matcher h = ATTR_HREF.matcher(tag);
            if (h.find()) {
                // Puede venir completa, relativa o sin protocolo ("//www.mediafire.com/file/...?dkey=...")
                HttpUrl u = resolve(base, unescape(h.group(1)));
                if (u != null && !u.toString().equals(pageUrl)) return u.toString();
            }
        }
        if (host.endsWith("mediafire.com")) {
            m = MF_DIRECT.matcher(html);
            if (m.find()) return unescape(m.group(1));
            m = MF_REPAIR.matcher(html);
            if (m.find()) return unescape(m.group(1));
        }

        // Google Drive: aviso de "no se puede analizar en busca de virus" con un formulario
        m = DRIVE_FORM.matcher(html);
        if (!m.find()) {
            m = DRIVE_FORM2.matcher(html);
            if (!m.find()) m = null;
        }
        if (m != null) {
            HttpUrl action = resolve(base, unescape(m.group(1)));
            if (action != null) {
                HttpUrl.Builder b = action.newBuilder();
                Matcher in = HIDDEN_INPUT.matcher(m.group(2));
                while (in.find()) {
                    Matcher n = ATTR_NAME.matcher(in.group());
                    Matcher v = ATTR_VALUE.matcher(in.group());
                    if (n.find()) b.setQueryParameter(n.group(1), v.find() ? unescape(v.group(1)) : "");
                }
                return b.build().toString();
            }
        }

        // Redirección con <meta refresh>
        m = META_REFRESH.matcher(html);
        if (m.find()) {
            HttpUrl u = resolve(base, unescape(m.group(1)));
            if (u != null) return u.toString();
        }

        // Página genérica: un enlace a un archivo descargable
        Set<String> files = new LinkedHashSet<>();
        String preferred = null;
        m = ANCHOR.matcher(html);
        while (m.find()) {
            Matcher h = ATTR_HREF.matcher(m.group(1));
            if (!h.find()) continue;
            HttpUrl u = resolve(base, unescape(h.group(1)));
            if (u == null) continue;
            String path = u.encodedPath().toLowerCase(Locale.ROOT);
            boolean isFile = false;
            for (String e : FILE_EXT) if (path.endsWith("." + e)) { isFile = true; break; }
            if (!isFile) continue;
            files.add(u.toString());
            String text = (m.group(1) + " " + m.group(2)).toLowerCase(Locale.ROOT);
            if (preferred == null && (text.contains("download") || text.contains("descarg"))) preferred = u.toString();
        }
        if (preferred != null) return preferred;
        if (files.size() == 1) return files.iterator().next();
        return null;
    }

    /** true si la página pide comprobar que eres una persona (CAPTCHA o verificación de Cloudflare). */
    public static boolean isChallenge(String html) {
        return html != null && CHALLENGE.matcher(html).find();
    }

    /** Devuelve la etiqueta HTML (de "<" a ">") que contiene la posición dada, respetando comillas. */
    static String enclosingTag(String html, int pos) {
        int start = html.lastIndexOf('<', pos);
        if (start < 0 || pos - start > 4000) return null;
        char quote = 0;
        for (int i = start + 1; i < html.length() && i - start < 6000; i++) {
            char c = html.charAt(i);
            if (quote != 0) { if (c == quote) quote = 0; }
            else if (c == '"' || c == '\'') quote = c;
            else if (c == '>') return html.substring(start, i + 1);
        }
        return null;
    }

    private static HttpUrl resolve(HttpUrl base, String href) {
        if (href == null || href.isEmpty() || href.startsWith("javascript:") || href.startsWith("#")) return null;
        HttpUrl abs = HttpUrl.parse(href);
        if (abs != null) return abs;
        return base == null ? null : base.resolve(href);
    }

    private static String decodeBase64(String s) {
        // okio acepta base64 normal y "url-safe", y funciona en todas las versiones de Android
        okio.ByteString b = okio.ByteString.decodeBase64(s.trim());
        return b == null ? null : b.utf8();
    }

    static String unescape(String s) {
        return s.trim().replace("&amp;", "&").replace("&#038;", "&").replace("&#38;", "&")
                .replace("&quot;", "\"").replace("&#039;", "'").replace("\\/", "/");
    }
}
