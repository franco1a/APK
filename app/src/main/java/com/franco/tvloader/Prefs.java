package com.franco.tvloader;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/** Ajustes, favoritos y recientes guardados en el dispositivo. */
public final class Prefs {
    private static final int MAX_RECENTS = 8;
    private final SharedPreferences sp;
    private final Context ctx;

    public Prefs(Context c) {
        ctx = c.getApplicationContext();
        sp = ctx.getSharedPreferences("tvloader", Context.MODE_PRIVATE);
    }

    public static boolean isTv(Context c) {
        PackageManager pm = c.getPackageManager();
        return pm.hasSystemFeature("android.software.leanback")
                || pm.hasSystemFeature("amazon.hardware.fire_tv")
                || !pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN);
    }

    public boolean autoInstall() { return sp.getBoolean("auto_install", true); }
    public void setAutoInstall(boolean v) { sp.edit().putBoolean("auto_install", v).apply(); }

    public boolean deleteAfterInstall() { return sp.getBoolean("delete_after", false); }
    public void setDeleteAfterInstall(boolean v) { sp.edit().putBoolean("delete_after", v).apply(); }

    public boolean javascript() { return sp.getBoolean("js", true); }
    public void setJavascript(boolean v) { sp.edit().putBoolean("js", v).apply(); }

    public boolean desktopMode() { return sp.getBoolean("desktop", false); }
    public void setDesktopMode(boolean v) { sp.edit().putBoolean("desktop", v).apply(); }

    public boolean cursor() { return sp.getBoolean("cursor", isTv(ctx)); }
    public void setCursor(boolean v) { sp.edit().putBoolean("cursor", v).apply(); }

    public String homePage() { return sp.getString("home", "https://www.google.com"); }
    public void setHomePage(String v) { sp.edit().putString("home", v).apply(); }

    /** APK que esperaba el permiso de instalación (Android cierra la app al concederlo). */
    public String pendingInstall() { return sp.getString("pending_install", null); }
    public void setPendingInstall(String path) {
        if (path == null) sp.edit().remove("pending_install").apply();
        else sp.edit().putString("pending_install", path).putLong("pending_at", System.currentTimeMillis()).apply();
    }
    public long pendingInstallAt() { return sp.getLong("pending_at", 0); }

    public boolean secureDnsAlways() { return sp.getBoolean("dns_always", false); }
    public void setSecureDnsAlways(boolean v) { sp.edit().putBoolean("dns_always", v).apply(); }

    // ---- actualizaciones de la propia app ----
    public boolean autoUpdate() { return sp.getBoolean("auto_update", true); }
    public void setAutoUpdate(boolean v) { sp.edit().putBoolean("auto_update", v).apply(); }
    public long lastUpdateCheck() { return sp.getLong("update_check", 0); }
    public void setLastUpdateCheck(long t) { sp.edit().putLong("update_check", t).apply(); }
    public long skippedUpdate() { return sp.getLong("update_skip", -1); }
    public void setSkippedUpdate(long code) { sp.edit().putLong("update_skip", code).apply(); }
    public String updateFile() { return sp.getString("update_file", null); }
    public void setUpdateFile(String path) { sp.edit().putString("update_file", path).apply(); }
    public long lastRunVersion() { return sp.getLong("last_run_version", -1); }
    public void setLastRunVersion(long v) { sp.edit().putLong("last_run_version", v).apply(); }

    public List<String> favorites() { return readList("favs"); }
    public List<String> recents() { return readList("recents"); }

    public boolean isFavorite(String url) { return url != null && favorites().contains(url); }

    public void toggleFavorite(String url) {
        List<String> l = favorites();
        if (!l.remove(url)) l.add(0, url);
        writeList("favs", l);
    }

    public void removeFavorite(String url) {
        List<String> l = favorites();
        l.remove(url);
        writeList("favs", l);
    }

    public void addRecent(String url) {
        if (url == null || url.startsWith("about:") || url.startsWith("data:")) return;
        List<String> l = recents();
        l.remove(url);
        l.add(0, url);
        while (l.size() > MAX_RECENTS) l.remove(l.size() - 1);
        writeList("recents", l);
    }

    public List<String> recentCodes() { return readList("codes"); }

    public void addRecentCode(String code) {
        List<String> l = recentCodes();
        l.remove(code);
        l.add(0, code);
        while (l.size() > 6) l.remove(l.size() - 1);
        writeList("codes", l);
    }

    public void clearHistory() {
        sp.edit().remove("recents").remove("codes").apply();
    }

    public void clearLists() {
        sp.edit().remove("favs").remove("recents").remove("codes").apply();
    }

    private List<String> readList(String key) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp.getString(key, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception ignored) { }
        return out;
    }

    private void writeList(String key, List<String> l) {
        JSONArray a = new JSONArray();
        for (String s : l) a.put(s);
        sp.edit().putString(key, a.toString()).apply();
    }
}
