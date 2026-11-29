package com.franco.tvloader;

import android.content.Context;
import android.net.Uri;
import android.os.Environment;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.net.URLEncoder;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Util {
    private Util() { }

    private static final String[] FILE_EXT = {
            "apk", "apks", "xapk", "zip", "rar", "7z", "tar", "gz", "obb", "bin", "img",
            "mp4", "mkv", "avi", "mov", "webm", "mp3", "m4a", "flac", "wav", "ogg",
            "jpg", "jpeg", "png", "gif", "webp", "pdf", "txt", "json", "xml", "m3u", "m3u8"
    };

    /** Convierte lo que escribió la persona en una URL válida, o en una búsqueda. */
    public static String normalize(String input) {
        String s = input == null ? "" : input.trim();
        if (s.isEmpty()) return null;
        if (s.matches("(?i)^[a-z][a-z0-9+.-]*://.*")) return fixShareLinks(s);
        boolean looksLikeHost = !s.contains(" ") && (s.contains(".") || s.startsWith("localhost")
                || s.matches("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?(/.*)?$"));
        if (looksLikeHost) return fixShareLinks("http://" + s);
        try {
            return "https://www.google.com/search?q=" + URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return "https://www.google.com/search?q=" + s;
        }
    }

    /** Convierte enlaces "para ver" de Dropbox y Google Drive en enlaces de descarga directa. */
    public static String fixShareLinks(String url) {
        try {
            Uri u = Uri.parse(url);
            String host = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
            if (host.endsWith("dropbox.com") && "0".equals(u.getQueryParameter("dl"))) {
                return url.replace("dl=0", "dl=1");
            }
            if (host.equals("drive.google.com")) {
                Matcher m = Pattern.compile("/file/d/([^/?#]+)").matcher(u.getPath() == null ? "" : u.getPath());
                String id = m.find() ? m.group(1) : u.getQueryParameter("id");
                if (id != null && (url.contains("/file/d/") || url.contains("uc?"))) {
                    return "https://drive.usercontent.google.com/download?id=" + id + "&export=download&confirm=t";
                }
            }
        } catch (Exception ignored) { }
        return url;
    }

    public static boolean looksLikeFile(String url) {
        Uri parsed = Uri.parse(url);
        String host = parsed.getHost() == null ? "" : parsed.getHost().toLowerCase(Locale.ROOT);
        String path = parsed.getPath() == null ? "" : parsed.getPath();
        // Enlaces "para compartir" de servicios de archivos: se descargan directamente
        if (host.endsWith("mediafire.com") && (path.startsWith("/file/") || path.startsWith("/download/")
                || path.startsWith("/file_premium/"))) return true;
        if (host.endsWith("download.mediafire.com") || host.matches("download\\d*\\.mediafire\\.com")) return true;
        String ext = extensionOf(parsed.getLastPathSegment());
        if (url.contains("drive.usercontent.google.com/download")) return true;
        if (url.contains("dropbox.com") && url.contains("dl=1")) return true;
        for (String e : FILE_EXT) if (e.equals(ext)) return true;
        return false;
    }

    public static String extensionOf(String name) {
        if (name == null) return "";
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    public static boolean isApk(File f) {
        return "apk".equals(extensionOf(f.getName()));
    }

    public static String mimeOf(String name) {
        String ext = extensionOf(name);
        if ("apk".equals(ext)) return "application/vnd.android.package-archive";
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        return m == null ? "application/octet-stream" : m;
    }

    public static String icon(String name) {
        String ext = extensionOf(name);
        switch (ext) {
            case "apk": case "apks": case "xapk": return "📦";
            case "zip": case "rar": case "7z": case "gz": case "tar": return "🗜";
            case "mp4": case "mkv": case "avi": case "mov": case "webm": return "🎬";
            case "mp3": case "m4a": case "flac": case "wav": case "ogg": return "🎵";
            case "jpg": case "jpeg": case "png": case "gif": case "webp": return "🖼";
            case "pdf": case "txt": return "📄";
            default: return "📁";
        }
    }

    public static String size(long b) {
        if (b < 0) return "?";
        if (b < 1024) return b + " B";
        double k = b / 1024.0;
        if (k < 1024) return String.format(Locale.US, "%.0f KB", k);
        double m = k / 1024.0;
        if (m < 1024) return String.format(Locale.US, "%.1f MB", m);
        return String.format(Locale.US, "%.2f GB", m / 1024.0);
    }

    public static File downloadDir(Context c) {
        File d = c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (d == null) d = new File(c.getFilesDir(), "downloads");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** Limpia un nombre de archivo para que sea seguro guardarlo. */
    public static String safeName(String name) {
        if (name == null) name = "";
        name = name.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1f]", "_").trim();
        while (name.startsWith(".")) name = name.substring(1);
        if (name.isEmpty()) name = "descarga";
        if (name.length() > 150) {
            String ext = extensionOf(name);
            name = name.substring(0, 140) + (ext.isEmpty() ? "" : "." + ext);
        }
        return name;
    }

    public static File uniqueFile(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        String ext = extensionOf(name);
        String base = ext.isEmpty() ? name : name.substring(0, name.length() - ext.length() - 1);
        for (int i = 1; i < 1000; i++) {
            f = new File(dir, base + " (" + i + ")" + (ext.isEmpty() ? "" : "." + ext));
            if (!f.exists()) return f;
        }
        return new File(dir, System.currentTimeMillis() + "_" + name);
    }
}
