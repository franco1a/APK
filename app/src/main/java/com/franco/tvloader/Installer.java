package com.franco.tvloader;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Instala APKs con el instalador del sistema y abre otros archivos con la app adecuada. */
public final class Installer {
    private Installer() { }

    public interface Listener {
        void onInstalled(String packageName, File apk);

        void onInstallMessage(String message);
    }

    /** Muestra un aviso dentro de la app si está abierta; si no, un Toast normal. */
    static void message(Context c, String msg) {
        Listener l = listener;
        if (l != null) l.onInstallMessage(msg);
        else Toast.makeText(c, msg, Toast.LENGTH_LONG).show();
    }

    /** Pantalla que quiere saber cuándo termina una instalación. */
    public static volatile Listener listener;

    public static boolean canInstall(Context c) {
        if (Build.VERSION.SDK_INT >= 26) return c.getPackageManager().canRequestPackageInstalls();
        try {
            return Settings.Secure.getInt(c.getContentResolver(), Settings.Secure.INSTALL_NON_MARKET_APPS) == 1;
        } catch (Exception e) {
            return true; // si no se puede saber, lo intentamos igual
        }
    }

    public static void openUnknownSourcesSettings(Activity a) {
        Intent[] tries;
        if (Build.VERSION.SDK_INT >= 26) {
            tries = new Intent[]{
                    new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())),
                    new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES),
                    new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
                    new Intent(Settings.ACTION_SECURITY_SETTINGS),
                    new Intent(Settings.ACTION_SETTINGS)};
        } else {
            tries = new Intent[]{
                    new Intent(Settings.ACTION_SECURITY_SETTINGS),
                    new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
                    new Intent(Settings.ACTION_SETTINGS)};
        }
        for (Intent i : tries) {
            try {
                a.startActivity(i);
                return;
            } catch (ActivityNotFoundException | SecurityException ignored) { }
        }
        Toast.makeText(a, "No se pudo abrir Ajustes", Toast.LENGTH_LONG).show();
    }

    static void askPermission(MainActivity a) {
        boolean ok = canInstall(a);
        String tv = Prefs.isTv(a)
                ? "\n\nFire TV: Configuración › Mi Fire TV › Opciones para desarrolladores › Instalar apps desconocidas › TVLoader."
                + "\nGoogle TV / Android TV: Ajustes › Apps › Seguridad y restricciones › Fuentes desconocidas › TVLoader."
                : "";
        a.sheet.open(R.drawable.ic_shield, Ui.ACCENT, ok ? "Permiso concedido" : "Permiso necesario",
                        (ok ? "TVLoader ya puede instalar apps. Puedes revisarlo en los ajustes del sistema."
                                : "Para instalar las apps que descargas, permite que TVLoader instale apps desconocidas.") + tv)
                .buttons(false,
                        new Sheet.Btn("Abrir ajustes", R.drawable.ic_settings, Sheet.PRIMARY, () -> openUnknownSourcesSettings(a)),
                        new Sheet.Btn(ok ? "Cerrar" : "Ahora no", R.drawable.ic_close, Sheet.NORMAL, null));
    }

    static void install(MainActivity a, File apk) {
        if (!canInstall(a)) {
            a.prefs.setPendingInstall(apk.getAbsolutePath());
            askPermission(a);
            return;
        }
        a.prefs.setPendingInstall(null);
        a.toast("Preparando la instalación…");
        final Context app = a.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            try {
                installWithSession(app, apk);
            } catch (Exception e) {
                main.post(() -> installLegacy(a, apk));
            }
        }, "instalar").start();
    }

    private static void installWithSession(Context c, File apk) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setSize(apk.length());
        int id = pi.createSession(params);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(apk);
                 OutputStream out = s.openWrite("base.apk", 0, apk.length())) {
                byte[] buf = new byte[256 * 1024];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                s.fsync(out);
            }
            Intent cb = new Intent(c, InstallReceiver.class).putExtra(InstallReceiver.EXTRA_FILE, apk.getAbsolutePath());
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent p = PendingIntent.getBroadcast(c, id, cb, flags);
            s.commit(p.getIntentSender());
        } catch (Exception e) {
            try { pi.abandonSession(id); } catch (Exception ignored) { }
            throw e;
        }
    }

    /** Método clásico por si el anterior falla en algún dispositivo. */
    @SuppressWarnings("deprecation")
    private static void installLegacy(Activity a, File apk) {
        try {
            Intent i = new Intent(Intent.ACTION_INSTALL_PACKAGE);
            if (Build.VERSION.SDK_INT >= 24) {
                i.setData(FilesProvider.uriFor(apk));
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } else {
                i.setDataAndType(Uri.fromFile(apk), "application/vnd.android.package-archive");
            }
            i.putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true);
            a.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(a, "No se pudo abrir el instalador: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    static void open(MainActivity a, File f) {
        if (Util.isApk(f)) {
            install(a, f);
            return;
        }
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(FilesProvider.uriFor(f), Util.mimeOf(f.getName()));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            a.startActivity(Intent.createChooser(i, "Abrir con"));
        } catch (Exception e) {
            a.toast("No hay ninguna app para abrir este tipo de archivo");
        }
    }

    /** Lee el nombre y versión de la app dentro de un APK. */
    public static String apkLabel(Context c, File apk) {
        try {
            PackageManager pm = c.getPackageManager();
            PackageInfo pi = pm.getPackageArchiveInfo(apk.getAbsolutePath(), 0);
            if (pi == null) return null;
            ApplicationInfo ai = pi.applicationInfo;
            ai.sourceDir = apk.getAbsolutePath();
            ai.publicSourceDir = apk.getAbsolutePath();
            String label = String.valueOf(pm.getApplicationLabel(ai));
            return label + (pi.versionName != null ? " v" + pi.versionName : "");
        } catch (Exception e) {
            return null;
        }
    }

    public static String apkPackage(Context c, File apk) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(), 0);
            return pi == null ? null : pi.packageName;
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean launch(Activity a, String pkg) {
        PackageManager pm = a.getPackageManager();
        Intent i = null;
        if (Build.VERSION.SDK_INT >= 21 && Prefs.isTv(a)) i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        if (i == null && Build.VERSION.SDK_INT >= 21) i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) return false;
        try {
            a.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isInstalled(Context c, String pkg) {
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static void uninstall(Activity a, String pkg) {
        try {
            a.startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg)));
        } catch (Exception e) {
            Toast.makeText(a, "No se pudo desinstalar", Toast.LENGTH_LONG).show();
        }
    }
}
