package com.franco.tvloader;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Busca si hay una versión nueva de TVLoader publicada como "versión oficial" (latest) en
 * GitHub Releases. Las compilaciones de prueba no cuentan: solo avisa cuando se publica una
 * actualización a propósito.
 */
final class Updater {
    private Updater() { }

    static final String LATEST_API = "https://api.github.com/repos/franco1a/APK/releases/latest";
    private static final Pattern CODE = Pattern.compile("versionCode\\s*[:=]\\s*(\\d+)");

    static final class Info {
        long code;
        String name, notes, apkUrl;
        long size;
    }

    static long installedCode(Context c) {
        try {
            PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    static String installedName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    /** Lee la respuesta de GitHub. Devuelve null si no hay APK o número de versión. */
    static Info parse(String json) throws Exception {
        JSONObject o = new JSONObject(json);
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null;
        Info i = new Info();
        String body = o.optString("body", "");
        Matcher m = CODE.matcher(body);
        if (!m.find()) return null;
        i.code = Long.parseLong(m.group(1));
        String name = o.optString("name", o.optString("tag_name", ""));
        i.name = name.replaceFirst("(?i)^TVLoader\\s*", "").trim();
        i.notes = cleanNotes(body);
        JSONArray assets = o.optJSONArray("assets");
        if (assets != null) {
            for (int k = 0; k < assets.length(); k++) {
                JSONObject a = assets.getJSONObject(k);
                if (a.optString("name").toLowerCase().endsWith(".apk")) {
                    i.apkUrl = a.optString("browser_download_url");
                    i.size = a.optLong("size", -1);
                    break;
                }
            }
        }
        return i.apkUrl == null || i.apkUrl.isEmpty() ? null : i;
    }

    static String cleanNotes(String body) {
        StringBuilder out = new StringBuilder();
        for (String line : body.replace("\r", "").split("\n")) {
            String l = line.trim();
            if (l.isEmpty() || l.startsWith("<!--") || CODE.matcher(l).find()) continue;
            l = l.replaceFirst("^#+\\s*", "").replaceFirst("^[-*]\\s+", "• ").replace("**", "");
            out.append(l).append('\n');
        }
        String s = out.toString().trim();
        return s.length() > 700 ? s.substring(0, 700) + "…" : s;
    }

    /** manual = la persona pulsó "Buscar actualizaciones" (se informa también si no hay nada). */
    static void check(MainActivity a, boolean manual) {
        a.prefs.setLastUpdateCheck(System.currentTimeMillis());
        if (manual) {
            a.sheet.open(R.drawable.ic_update, Ui.ACCENT, "Buscando actualizaciones…", "Consultando la última versión publicada.")
                    .progress(true, 0)
                    .buttons(false, new Sheet.Btn("Cancelar", R.drawable.ic_close, Sheet.NORMAL, null));
        }
        final Object token = new Object();
        if (manual) a.sheet.owner(token);
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            Info info = null;
            String error = null;
            boolean none = false;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(LATEST_API).openConnection();
                c.setConnectTimeout(12000);
                c.setReadTimeout(15000);
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setRequestProperty("User-Agent", "TVLoader-updater");
                int code = c.getResponseCode();
                if (code == 404) {
                    none = true; // todavía no se ha publicado ninguna versión oficial
                } else if (code >= 400) {
                    error = "El servidor de actualizaciones respondió con error " + code + ".";
                } else {
                    try (InputStream in = c.getInputStream()) {
                        ByteArrayOutputStream b = new ByteArrayOutputStream();
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
                        info = parse(b.toString("UTF-8"));
                    }
                    if (info == null) none = true;
                }
                c.disconnect();
            } catch (Exception e) {
                error = Downloader.friendly(e);
            }
            final Info fi = info;
            final String fe = error;
            final boolean fn = none;
            main.post(() -> {
                if (a.isFinishing()) return;
                if (manual && !a.sheet.isOwnedBy(token)) return; // cancelado
                long current = installedCode(a);
                if (fi != null && fi.code > current) {
                    if (!manual && a.prefs.skippedUpdate() == fi.code) return;
                    offer(a, fi);
                } else if (manual) {
                    if (fe != null) {
                        a.sheet.open(R.drawable.ic_error, Ui.DANGER, "No se pudo comprobar", fe)
                                .buttons(false, new Sheet.Btn("Entendido", R.drawable.ic_check, Sheet.PRIMARY, null));
                    } else {
                        a.sheet.open(R.drawable.ic_check, Ui.ACCENT, "Tienes la última versión",
                                        "TVLoader " + installedName(a) + " está al día.")
                                .buttons(false, new Sheet.Btn("Perfecto", R.drawable.ic_check, Sheet.PRIMARY, null));
                    }
                }
            });
        }, "actualizaciones").start();
    }

    static void offer(MainActivity a, Info i) {
        String msg = "Versión " + i.name + (i.size > 0 ? "  ·  " + Util.size(i.size) : "")
                + "\nTienes la " + installedName(a) + "."
                + (i.notes.isEmpty() ? "" : "\n\nNovedades:\n" + i.notes);
        a.sheet.open(R.drawable.ic_update, Ui.ACCENT, "Nueva versión disponible", msg)
                .buttons(false,
                        new Sheet.Btn("Actualizar ahora", R.drawable.ic_download, Sheet.PRIMARY, () -> a.downloads.startUpdate(i)),
                        new Sheet.Btn("Más tarde", R.drawable.ic_close, Sheet.NORMAL, null),
                        new Sheet.Btn("Omitir", R.drawable.ic_arrow_forward, Sheet.NORMAL, () -> {
                            a.prefs.setSkippedUpdate(i.code);
                            a.toast("No volveremos a avisarte de la versión " + i.name);
                        }));
    }
}
