package com.franco.tvloader;

import java.io.File;

/** Muestra el progreso de las descargas en una ventana dentro de la app. */
final class DownloadController implements Downloader.Listener {
    private final MainActivity a;
    private final Object token = new Object();
    private Downloader dl;
    private Downloader.State shown;
    private boolean autoInstalled, updateMode;
    private String updateName;
    private String ua, cookie, referer;

    DownloadController(MainActivity a) {
        this.a = a;
    }

    /** Descarga la nueva versión de TVLoader y abre el instalador para reemplazar la actual. */
    void startUpdate(Updater.Info info) {
        start(info.apkUrl, null, null, null, "TVLoader-" + info.name.replaceAll("[^\\w.-]", "") + ".apk");
        updateMode = true;
        updateName = info.name;
        build(dl);
    }

    void start(String url, String ua, String cookie, String referer, String name) {
        if (url == null) return;
        updateMode = false;
        this.ua = ua;
        this.cookie = cookie;
        this.referer = referer;
        autoInstalled = false;
        shown = null;
        dl = Downloader.start(a, url, ua, cookie, referer, name);
        dl.setListener(this);
        build(dl);
    }

    /** Vuelve a mostrar la ventana de la descarga actual (desde el menú lateral). */
    void reopen() {
        if (dl != null) build(dl);
    }

    /** Tras girar la pantalla, se vuelve a conectar con la descarga que seguía en curso. */
    void attach(Downloader d) {
        dl = d;
        shown = d.state;
        d.setListener(this);
        a.updateDownloadIndicator(d);
    }

    void detach() {
        if (dl != null) dl.setListener(null);
    }

    @Override
    public void onUpdate(Downloader d) {
        if (d != dl || a.isFinishing()) return;
        a.updateDownloadIndicator(d);
        boolean mine = a.sheet.isOwnedBy(token);
        boolean changed = d.state != shown;
        if (changed && (mine || d.state == Downloader.State.DONE || d.state == Downloader.State.ERROR)) {
            build(d);
        } else if (mine && d.state == Downloader.State.RUNNING) {
            progress(d);
        }
        if (changed && d.state == Downloader.State.DONE) a.filesChanged();
        shown = d.state;
    }

    private void build(Downloader d) {
        shown = d.state;
        switch (d.state) {
            case RUNNING:
                a.sheet.open(updateMode ? R.drawable.ic_update : R.drawable.ic_download, Ui.ACCENT,
                                updateMode ? "Descargando la versión " + updateName : "Descargando",
                                d.fileName != null ? d.fileName : "Conectando con el servidor…")
                        .owner(token)
                        .onCancel(() -> a.toast("La descarga continúa en segundo plano"))
                        .buttons(false,
                                new Sheet.Btn("Segundo plano", R.drawable.ic_arrow_back, Sheet.NORMAL,
                                        () -> a.toast("La descarga continúa en segundo plano")),
                                new Sheet.Btn("Cancelar", R.drawable.ic_close, Sheet.DANGER, () -> {
                                    d.cancel();
                                    a.toast("Descarga cancelada");
                                }));
                progress(d);
                break;
            case DONE: {
                File f = d.file;
                if (updateMode) {
                    // Actualización de la propia app: se instala encima de la versión actual.
                    a.prefs.setUpdateFile(f.getAbsolutePath());
                    a.sheet.open(R.drawable.ic_update, Ui.ACCENT, "Actualización lista",
                                    "Confirma en la siguiente pantalla para reemplazar la versión actual por la " + updateName
                                            + ". TVLoader se reiniciará solo; tus favoritos y ajustes se conservan.")
                            .owner(token)
                            .progress(false, 1000)
                            .buttons(false,
                                    new Sheet.Btn("Instalar actualización", R.drawable.ic_download, Sheet.PRIMARY,
                                            () -> Installer.install(a, f)),
                                    new Sheet.Btn("Más tarde", R.drawable.ic_close, Sheet.NORMAL, null));
                    if (!autoInstalled) {
                        autoInstalled = true;
                        a.content.postDelayed(() -> Installer.install(a, f), 400);
                    }
                    break;
                }
                boolean apk = Util.isApk(f);
                long t0 = System.currentTimeMillis();
                String label = apk ? Installer.apkLabel(a, f) : null;
                android.util.Log.i("TVLoader", "apkLabel " + label + " en " + (System.currentTimeMillis() - t0) + " ms");
                a.sheet.open(Ui.typeIcon(f.getName()), Ui.typeColor(f.getName()), "Descarga completa", f.getName())
                        .owner(token)
                        .progress(false, 1000)
                        .stats(Util.size(f.length()) + (label != null ? "   ·   " + label : ""))
                        .buttons(false,
                                new Sheet.Btn(apk ? "Instalar" : "Abrir", apk ? R.drawable.ic_download : R.drawable.ic_open,
                                        Sheet.PRIMARY, () -> Installer.open(a, f)),
                                new Sheet.Btn("Eliminar", R.drawable.ic_delete, Sheet.DANGER, () -> {
                                    if (f.delete()) a.toast("Archivo eliminado");
                                    a.filesChanged();
                                }),
                                new Sheet.Btn("Cerrar", R.drawable.ic_close, Sheet.NORMAL, null));
                if (apk && !autoInstalled && a.prefs.autoInstall()) {
                    autoInstalled = true;
                    a.content.postDelayed(() -> Installer.install(a, f), 350);
                }
                break;
            }
            case ERROR:
                if (d.needsHuman) {
                    // CAPTCHA o verificación: la persona la completa en el navegador de la app y la
                    // descarga que inicie allí la toma TVLoader.
                    if (a.sheet.isOwnedBy(token)) a.sheet.dismiss();
                    a.toast("El sitio pide comprobar que eres una persona. Complétalo y pulsa Descargar.");
                    a.openBrowser(d.url);
                    break;
                }
                a.sheet.open(R.drawable.ic_error, Ui.DANGER,
                                d.isWebPage ? "Este enlace es una página" : "No se pudo descargar", d.error)
                        .owner(token)
                        .buttons(false,
                                d.isWebPage
                                        ? new Sheet.Btn("Abrir en el navegador", R.drawable.ic_globe, Sheet.PRIMARY,
                                                () -> a.openBrowser(d.url))
                                        : new Sheet.Btn("Reintentar", R.drawable.ic_refresh, Sheet.PRIMARY,
                                                () -> start(d.url, ua, cookie, referer, d.fileName)),
                                new Sheet.Btn("Cerrar", R.drawable.ic_close, Sheet.NORMAL, null));
                break;
            case CANCELLED:
                if (a.sheet.isOwnedBy(token)) a.sheet.dismiss();
                break;
        }
    }

    private void progress(Downloader d) {
        String msg = d.fileName != null ? d.fileName : "Conectando con el servidor…";
        if (d.status != null && !d.status.isEmpty()) msg += "\n" + d.status;
        a.sheet.setMessage(msg);
        if (d.total > 0) {
            a.sheet.progress(false, (int) (d.done * 1000 / d.total))
                    .stats((d.done * 100 / d.total) + "%    ·    " + Util.size(d.done) + " de " + Util.size(d.total)
                            + "    ·    " + Util.size(d.speed) + "/s");
        } else {
            a.sheet.progress(true, 0).stats(Util.size(d.done) + "    ·    " + Util.size(d.speed) + "/s");
        }
    }
}
