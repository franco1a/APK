package com.franco.tvloader;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/** Muestra el progreso de una descarga y ofrece instalar / abrir el archivo. */
public class DownloadActivity extends Activity implements Downloader.Listener, Installer.Listener {
    public static final String EXTRA_URL = "url";
    public static final String EXTRA_UA = "ua";
    public static final String EXTRA_COOKIE = "cookie";
    public static final String EXTRA_REFERER = "referer";
    public static final String EXTRA_NAME = "name";

    private Downloader dl;
    private TextView title, name, urlView, stats;
    private ProgressBar bar;
    private Button primary, delete, cancel;
    private boolean autoHandled;
    private String installedPkg;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_download);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        title = findViewById(R.id.dlTitle);
        name = findViewById(R.id.dlName);
        urlView = findViewById(R.id.dlUrl);
        stats = findViewById(R.id.dlStats);
        bar = findViewById(R.id.dlProgress);
        primary = findViewById(R.id.dlPrimary);
        delete = findViewById(R.id.dlDelete);
        cancel = findViewById(R.id.dlCancel);

        String url = getIntent().getStringExtra(EXTRA_URL);
        if (url == null) { finish(); return; }

        Downloader cur = Downloader.current();
        if (cur != null && cur.state == Downloader.State.RUNNING && Util.fixShareLinks(url).equals(cur.url)) {
            dl = cur; // volvemos a una descarga que ya estaba en curso
        } else {
            dl = Downloader.start(this, url,
                    getIntent().getStringExtra(EXTRA_UA),
                    getIntent().getStringExtra(EXTRA_COOKIE),
                    getIntent().getStringExtra(EXTRA_REFERER),
                    getIntent().getStringExtra(EXTRA_NAME));
        }
        urlView.setText(dl.url);

        cancel.setOnClickListener(v -> {
            if (dl.state == Downloader.State.RUNNING) dl.cancel();
            finish();
        });
        delete.setOnClickListener(v -> {
            if (dl.file != null && dl.file.delete()) Toast.makeText(this, "Archivo eliminado", Toast.LENGTH_SHORT).show();
            finish();
        });
        primary.setOnClickListener(v -> onPrimary());
        cancel.requestFocus();
        Installer.listener = this;
        dl.setListener(this);
    }

    private void onPrimary() {
        if (installedPkg != null) {
            if (!Installer.launch(this, installedPkg)) Toast.makeText(this, "Esta app no tiene pantalla de inicio", Toast.LENGTH_LONG).show();
            return;
        }
        if (dl.state == Downloader.State.ERROR || dl.state == Downloader.State.CANCELLED) {
            dl = Downloader.start(this, dl.url, getIntent().getStringExtra(EXTRA_UA),
                    getIntent().getStringExtra(EXTRA_COOKIE), getIntent().getStringExtra(EXTRA_REFERER),
                    getIntent().getStringExtra(EXTRA_NAME));
            dl.setListener(this);
            return;
        }
        if (dl.file != null && dl.file.exists()) Installer.open(this, dl.file);
    }

    @Override
    public void onUpdate(Downloader d) {
        if (d != dl || isFinishing()) return;
        if (d.fileName != null) name.setText(Util.icon(d.fileName) + "  " + d.fileName);
        switch (d.state) {
            case RUNNING:
                title.setText("Descargando…");
                if (d.total > 0) {
                    bar.setIndeterminate(false);
                    bar.setProgress((int) (d.done * 1000 / d.total));
                    stats.setText(Util.size(d.done) + " de " + Util.size(d.total) + "  ·  "
                            + (d.done * 100 / d.total) + "%  ·  " + Util.size(d.speed) + "/s");
                } else {
                    bar.setIndeterminate(true);
                    stats.setText(Util.size(d.done) + "  ·  " + Util.size(d.speed) + "/s");
                }
                primary.setVisibility(View.GONE);
                delete.setVisibility(View.GONE);
                cancel.setText("Cancelar");
                break;
            case DONE: {
                File f = d.file;
                boolean apk = Util.isApk(f);
                title.setText("✔ Descarga completa");
                bar.setIndeterminate(false);
                bar.setProgress(1000);
                String label = apk ? Installer.apkLabel(this, f) : null;
                stats.setText(Util.size(f.length()) + (label != null ? "  ·  " + label : ""));
                primary.setText(apk ? "Instalar" : "Abrir");
                primary.setVisibility(View.VISIBLE);
                delete.setVisibility(View.VISIBLE);
                cancel.setText("Cerrar");
                primary.requestFocus();
                if (apk && !autoHandled && new Prefs(this).autoInstall()) {
                    autoHandled = true;
                    Installer.install(this, f);
                }
                break;
            }
            case ERROR:
                title.setText("✖ Error en la descarga");
                bar.setIndeterminate(false);
                bar.setProgress(0);
                stats.setText(d.error);
                primary.setText("Reintentar");
                primary.setVisibility(View.VISIBLE);
                delete.setVisibility(View.GONE);
                cancel.setText("Cerrar");
                primary.requestFocus();
                break;
            case CANCELLED:
                title.setText("Descarga cancelada");
                bar.setIndeterminate(false);
                primary.setText("Reintentar");
                primary.setVisibility(View.VISIBLE);
                cancel.setText("Cerrar");
                break;
        }
    }

    @Override
    public void onInstalled(String pkg, File apk) {
        runOnUiThread(() -> {
            if (isFinishing()) return;
            installedPkg = pkg;
            title.setText("✔ App instalada");
            primary.setText("Abrir app");
            primary.setVisibility(pkg != null ? View.VISIBLE : View.GONE);
            boolean exists = apk != null && apk.exists();
            delete.setText("Borrar APK");
            delete.setVisibility(exists ? View.VISIBLE : View.GONE);
            cancel.setText("Listo");
            primary.requestFocus();
        });
    }

    @Override
    public void onBackPressed() {
        // Atrás deja la descarga corriendo en segundo plano; "Cancelar" la detiene.
        if (dl != null && dl.state == Downloader.State.RUNNING) {
            Toast.makeText(this, "La descarga sigue en segundo plano", Toast.LENGTH_SHORT).show();
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (dl != null) dl.setListener(null);
        if (Installer.listener == this) Installer.listener = null;
        super.onDestroy();
    }
}
