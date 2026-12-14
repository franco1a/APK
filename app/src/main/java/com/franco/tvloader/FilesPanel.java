package com.franco.tvloader;

import android.os.StatFs;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.text.DateFormat;
import java.util.Arrays;
import java.util.Date;

/** Archivos descargados: instalar, abrir, desinstalar o eliminar. */
final class FilesPanel extends Panel {
    private final LinearLayout list;
    private final TextView subtitle;
    private View firstRow;

    FilesPanel(MainActivity a) {
        super(a, R.layout.panel_list);
        ((TextView) root.findViewById(R.id.listTitle)).setText("Mis archivos");
        subtitle = root.findViewById(R.id.listSubtitle);
        list = root.findViewById(R.id.list);
    }

    @Override
    void onShow() {
        refresh();
    }

    void refresh() {
        list.removeAllViews();
        firstRow = null;
        File dir = Util.downloadDir(a);
        File[] all = dir.listFiles();
        int count = 0;
        if (all != null) {
            Arrays.sort(all, (x, y) -> Long.compare(y.lastModified(), x.lastModified()));
            DateFormat df = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
            java.util.List<File> pending = new java.util.ArrayList<>();
            for (File f : all) {
                if (!f.isFile() || f.getName().startsWith(".")) continue;
                count++;
                boolean apk = Util.isApk(f);
                Installer.ApkInfo info = apk ? Installer.cachedInfo(f) : null;
                if (apk && info == null) pending.add(f);
                String label = info != null ? info.label : null;
                String pkg = info != null ? info.pkg : null;
                String badge = apk ? (pkg != null && Installer.isInstalled(a, pkg) ? "Instalada" : "APK") : null;
                String sub = Util.size(f.length()) + "   ·   " + df.format(new Date(f.lastModified()))
                        + (label != null ? "   ·   " + label : "");
                View row = Ui.row(a, list, Ui.typeIcon(f.getName()), Ui.typeColor(f.getName()), f.getName(), sub, badge);
                row.setOnClickListener(v -> actions(f));
                row.setOnLongClickListener(v -> { confirmDelete(f); return true; });
                list.addView(row);
                if (firstRow == null) firstRow = row;
            }
            if (!pending.isEmpty()) readInBackground(pending);
        }
        long free = -1;
        try { free = new StatFs(dir.getAbsolutePath()).getAvailableBytes(); } catch (Exception ignored) { }
        subtitle.setText((count == 1 ? "1 archivo" : count + " archivos") + "   ·   " + Util.size(free) + " libres");
        if (count == 0) {
            Ui.empty(a, list, R.drawable.ic_folder, "Aún no hay descargas",
                    "Los archivos que descargues con un código, una dirección o desde el navegador aparecerán aquí.");
        }
    }

    /** Lee los datos de los APK sin congelar la pantalla y vuelve a pintar la lista al terminar. */
    private void readInBackground(java.util.List<File> files) {
        if (reading) return;
        reading = true;
        final android.content.Context app = a.getApplicationContext();
        new Thread(() -> {
            for (File f : files) Installer.info(app, f);
            a.runOnUiThread(() -> {
                reading = false;
                if (a.isFinishing() || !root.isShown()) return;
                View focused = a.getCurrentFocus();
                int index = focused != null ? list.indexOfChild(focused) : -1;
                refresh();
                if (index >= 0 && index < list.getChildCount()) list.getChildAt(index).requestFocus();
            });
        }, "apk-info").start();
    }

    private boolean reading;

    private void actions(File f) {
        boolean apk = Util.isApk(f);
        Installer.ApkInfo info = apk ? Installer.cachedInfo(f) : null;
        String pkg = info != null ? info.pkg : null;
        boolean installed = pkg != null && Installer.isInstalled(a, pkg);
        String label = info != null ? info.label : null;
        a.sheet.open(Ui.typeIcon(f.getName()), Ui.typeColor(f.getName()), f.getName(),
                        Util.size(f.length()) + (label != null ? "  ·  " + label : ""))
                .buttons(true,
                        new Sheet.Btn(apk ? (installed ? "Actualizar / reinstalar" : "Instalar") : "Abrir",
                                apk ? R.drawable.ic_download : R.drawable.ic_open, Sheet.PRIMARY,
                                () -> Installer.open(a, f)),
                        installed ? new Sheet.Btn("Abrir la app", R.drawable.ic_open, Sheet.NORMAL, () -> {
                            if (!Installer.launch(a, pkg)) a.toast("Esta app no tiene pantalla de inicio");
                        }) : null,
                        installed ? new Sheet.Btn("Desinstalar la app", R.drawable.ic_uninstall, Sheet.NORMAL,
                                () -> Installer.uninstall(a, pkg)) : null,
                        new Sheet.Btn("Eliminar archivo", R.drawable.ic_delete, Sheet.DANGER, () -> confirmDelete(f)),
                        new Sheet.Btn("Cancelar", R.drawable.ic_close, Sheet.NORMAL, null));
    }

    private void confirmDelete(File f) {
        a.sheet.open(R.drawable.ic_delete, Ui.DANGER, "¿Eliminar este archivo?", f.getName())
                .buttons(false,
                        new Sheet.Btn("Cancelar", R.drawable.ic_close, Sheet.NORMAL, null),
                        new Sheet.Btn("Eliminar", R.drawable.ic_delete, Sheet.DANGER, () -> {
                            if (f.delete()) a.toast("Archivo eliminado");
                            refresh();
                            a.focusCurrentPanel();
                        }));
    }

    @Override
    View defaultFocus() {
        return firstRow;
    }
}
