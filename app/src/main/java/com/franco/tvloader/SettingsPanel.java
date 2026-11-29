package com.franco.tvloader;

import android.view.LayoutInflater;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebStorage;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

/** Ajustes de la app con filas grandes y fáciles de usar con el control. */
final class SettingsPanel extends Panel {
    private interface Getter { boolean get(); }
    private interface Setter { void set(boolean v); }

    private final LinearLayout list;
    private final java.util.List<Runnable> refreshers = new java.util.ArrayList<>();
    private View first;
    private TextView permDesc;

    SettingsPanel(MainActivity a) {
        super(a, R.layout.panel_settings);
        list = root.findViewById(R.id.settingsList);
        Prefs p = a.prefs;

        section("Descargas e instalación");
        View perm = action(R.drawable.ic_shield, Ui.ACCENT, "Permiso para instalar apps", "",
                () -> Installer.askPermission(a));
        permDesc = perm.findViewById(R.id.rowSub);
        toggle(R.drawable.ic_download, Ui.ACCENT, "Instalar al terminar",
                "Abre el instalador automáticamente cuando termina de descargarse un APK",
                p::autoInstall, p::setAutoInstall);
        toggle(R.drawable.ic_delete, Ui.AMBER, "Borrar APK tras instalar",
                "Libera espacio eliminando el archivo después de una instalación correcta",
                p::deleteAfterInstall, p::setDeleteAfterInstall);

        section("Conexión");
        toggle(R.drawable.ic_shield, Ui.ACCENT, "Usar siempre DNS seguro",
                "Por defecto se activa solo cuando tu proveedor bloquea o no encuentra un sitio. "
                        + "Actívalo si muchas páginas no te cargan",
                p::secureDnsAlways, v -> { p.setSecureDnsAlways(v); HttpCore.alwaysSecureDns = v; });

        section("Navegador");
        toggle(R.drawable.ic_mouse, Ui.BLUE, "Cursor del control remoto",
                "Mueve un puntero con las flechas para hacer clic en cualquier parte de la página",
                p::cursor, v -> { p.setCursor(v); a.browser.applySettings(); });
        toggle(R.drawable.ic_code, Ui.PURPLE, "JavaScript",
                "Necesario para la mayoría de las páginas modernas",
                p::javascript, v -> { p.setJavascript(v); a.browser.applySettings(); });
        toggle(R.drawable.ic_desktop, Ui.SLATE, "Versión de escritorio",
                "Pide a las páginas su versión para computadora",
                p::desktopMode, v -> { p.setDesktopMode(v); a.browser.applySettings(); });
        action(R.drawable.ic_refresh, Ui.SLATE, "Borrar datos del navegador",
                "Elimina cookies, sesiones y caché", () -> {
                    CookieManager.getInstance().removeAllCookies(null);
                    WebStorage.getInstance().deleteAllData();
                    a.browser.web.clearCache(true);
                    a.browser.web.clearHistory();
                    a.toast("Datos del navegador borrados");
                });

        section("Actualizaciones");
        View upd = action(R.drawable.ic_update, Ui.ACCENT, "Buscar actualizaciones",
                "Versión instalada: " + Updater.installedName(a), () -> Updater.check(a, true));
        toggle(R.drawable.ic_update, Ui.BLUE, "Avisar de nuevas versiones",
                "Al abrir la app, comprueba si se publicó una versión nueva y ofrece instalarla",
                p::autoUpdate, p::setAutoUpdate);

        String version = "1.0";
        try { version = a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName; } catch (Exception ignored) { }
        TextView about = new TextView(a);
        about.setText("TVLoader " + version + "\nArchivos guardados en: " + Util.downloadDir(a).getAbsolutePath());
        about.setTextColor(Ui.FAINT);
        about.setTextSize(13);
        about.setLineSpacing(0, 1.3f);
        about.setPadding(Ui.dp(a, 4), Ui.dp(a, 24), 0, 0);
        list.addView(about);
    }

    private void section(String title) {
        TextView h = (TextView) LayoutInflater.from(a).inflate(R.layout.section_header, list, false);
        h.setText(title);
        list.addView(h);
    }

    private void toggle(int icon, int color, String title, String desc, Getter get, Setter set) {
        View row = LayoutInflater.from(a).inflate(R.layout.setting_row, list, false);
        Ui.tile(row.findViewById(R.id.setTile), row.findViewById(R.id.setIcon), icon, color, 14);
        ((TextView) row.findViewById(R.id.setTitle)).setText(title);
        ((TextView) row.findViewById(R.id.setDesc)).setText(desc);
        Switch sw = row.findViewById(R.id.setSwitch);
        // Todos los interruptores comparten id: sin esto Android copiaría el estado de uno a todos al recrear.
        sw.setSaveEnabled(false);
        sw.setChecked(get.get());
        refreshers.add(() -> sw.setChecked(get.get()));
        row.setOnClickListener(v -> {
            boolean nv = !sw.isChecked();
            sw.setChecked(nv);
            set.set(nv);
        });
        Ui.focus(row, 1.015f);
        list.addView(row);
        if (first == null) first = row;
    }

    private View action(int icon, int color, String title, String desc, Runnable r) {
        View row = Ui.row(a, list, icon, color, title, desc, null);
        TextView sub = row.findViewById(R.id.rowSub);
        sub.setSingleLine(false);
        sub.setMaxLines(3);
        row.setOnClickListener(v -> r.run());
        list.addView(row);
        if (first == null) first = row;
        return row;
    }

    @Override
    void onShow() {
        for (Runnable r : refreshers) r.run();
        boolean ok = Installer.canInstall(a);
        permDesc.setVisibility(View.VISIBLE);
        permDesc.setText(ok ? "Concedido: TVLoader puede instalar apps"
                : "Pendiente: pulsa aquí para permitir instalar apps descargadas");
    }

    @Override
    View defaultFocus() {
        return first;
    }
}
