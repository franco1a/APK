package com.franco.tvloader;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.webkit.CookieManager;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

public class SettingsActivity extends Activity {
    private Prefs prefs;
    private EditText home;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_settings);
        prefs = new Prefs(this);

        bind(R.id.sAutoInstall, prefs.autoInstall(), prefs::setAutoInstall);
        bind(R.id.sDeleteAfter, prefs.deleteAfterInstall(), prefs::setDeleteAfterInstall);
        bind(R.id.sJs, prefs.javascript(), prefs::setJavascript);
        bind(R.id.sDesktop, prefs.desktopMode(), prefs::setDesktopMode);
        bind(R.id.sCursor, prefs.cursor(), prefs::setCursor);
        ((CheckBox) findViewById(R.id.sDeleteAfter)).setText("Borrar el APK automáticamente después de instalarlo");

        home = findViewById(R.id.sHome);
        home.setText(prefs.homePage());

        findViewById(R.id.sUnknown).setOnClickListener(v -> {
            if (Installer.canInstall(this)) Toast.makeText(this, "✔ El permiso ya está concedido", Toast.LENGTH_SHORT).show();
            Installer.askPermission(this);
        });
        findViewById(R.id.sClearData).setOnClickListener(v -> {
            CookieManager.getInstance().removeAllCookies(null);
            WebStorage.getInstance().deleteAllData();
            new WebView(this).clearCache(true);
            Toast.makeText(this, "Datos del navegador borrados", Toast.LENGTH_SHORT).show();
        });
        findViewById(R.id.sClearFavs).setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("¿Borrar favoritos y recientes?")
                .setPositiveButton("Borrar", (d, w) -> { prefs.clearLists(); Toast.makeText(this, "Listo", Toast.LENGTH_SHORT).show(); })
                .setNegativeButton("Cancelar", null).show());

        String version = "1.0";
        try { version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        ((TextView) findViewById(R.id.sAbout)).setText("TVLoader " + version
                + "\nLos archivos se guardan en: " + Util.downloadDir(this).getAbsolutePath());
        findViewById(R.id.sAutoInstall).requestFocus();
    }

    @Override
    protected void onPause() {
        super.onPause();
        String h = Util.normalize(home.getText().toString());
        if (h != null) prefs.setHomePage(h);
    }

    private interface Setter { void set(boolean v); }

    private void bind(int id, boolean value, Setter setter) {
        CheckBox c = findViewById(id);
        c.setChecked(value);
        c.setOnCheckedChangeListener((btn, checked) -> setter.set(checked));
    }
}
