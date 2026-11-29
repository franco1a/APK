package com.franco.tvloader;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.StatFs;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

/** Lista de archivos descargados: instalar, abrir, borrar. */
public class FilesActivity extends Activity {
    private final List<File> files = new ArrayList<>();
    private final List<String> subs = new ArrayList<>();
    private ListView list;
    private TextView empty, info;
    private Adapter adapter;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_files);
        list = findViewById(R.id.filesList);
        empty = findViewById(R.id.filesEmpty);
        info = findViewById(R.id.filesInfo);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setItemsCanFocus(false);
        list.setOnItemClickListener((p, v, pos, id) -> actions(files.get(pos)));
        list.setOnItemLongClickListener((p, v, pos, id) -> { confirmDelete(files.get(pos)); return true; });
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        files.clear();
        subs.clear();
        File dir = Util.downloadDir(this);
        File[] all = dir.listFiles();
        if (all != null) {
            Arrays.sort(all, (a, c) -> Long.compare(c.lastModified(), a.lastModified()));
            for (File f : all) {
                if (!f.isFile() || f.getName().startsWith(".")) continue;
                files.add(f);
                String label = Util.isApk(f) ? Installer.apkLabel(this, f) : null;
                subs.add(Util.size(f.length()) + "  ·  "
                        + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(f.lastModified()))
                        + (label != null ? "  ·  " + label : ""));
            }
        }
        long free = -1;
        try { free = new StatFs(dir.getAbsolutePath()).getAvailableBytes(); } catch (Exception ignored) { }
        info.setText(files.size() + " archivo(s)  ·  Espacio libre: " + Util.size(free));
        empty.setVisibility(files.isEmpty() ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
        if (!files.isEmpty()) list.requestFocus();
    }

    private void actions(File f) {
        boolean apk = Util.isApk(f);
        String pkg = apk ? Installer.apkPackage(this, f) : null;
        boolean installed = pkg != null && Installer.isInstalled(this, pkg);
        List<String> opts = new ArrayList<>();
        opts.add(apk ? (installed ? "Reinstalar / actualizar" : "Instalar") : "Abrir");
        if (installed) opts.add("Abrir app instalada");
        if (installed) opts.add("Desinstalar app");
        opts.add("Eliminar archivo");
        new AlertDialog.Builder(this)
                .setTitle(f.getName())
                .setItems(opts.toArray(new String[0]), (d, w) -> {
                    String o = opts.get(w);
                    if (o.startsWith("Instalar") || o.startsWith("Reinstalar") || o.equals("Abrir")) Installer.open(this, f);
                    else if (o.equals("Abrir app instalada")) {
                        if (!Installer.launch(this, pkg)) Toast.makeText(this, "Esta app no tiene pantalla de inicio", Toast.LENGTH_LONG).show();
                    } else if (o.equals("Desinstalar app")) Installer.uninstall(this, pkg);
                    else confirmDelete(f);
                })
                .show();
    }

    private void confirmDelete(File f) {
        new AlertDialog.Builder(this)
                .setTitle("¿Eliminar archivo?")
                .setMessage(f.getName())
                .setPositiveButton("Eliminar", (d, w) -> {
                    if (f.delete()) Toast.makeText(this, "Eliminado", Toast.LENGTH_SHORT).show();
                    load();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private class Adapter extends BaseAdapter {
        @Override public int getCount() { return files.size(); }
        @Override public Object getItem(int i) { return files.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            if (v == null) v = getLayoutInflater().inflate(R.layout.row_item, parent, false);
            File f = files.get(i);
            ((TextView) v.findViewById(R.id.rowIcon)).setText(Util.icon(f.getName()));
            ((TextView) v.findViewById(R.id.rowTitle)).setText(f.getName());
            ((TextView) v.findViewById(R.id.rowSub)).setText(subs.get(i));
            v.setDuplicateParentStateEnabled(false);
            return v;
        }
    }
}
