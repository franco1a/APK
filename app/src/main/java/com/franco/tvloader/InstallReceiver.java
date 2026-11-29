package com.franco.tvloader;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

import java.io.File;

/** Recibe el resultado del instalador del sistema. */
public class InstallReceiver extends BroadcastReceiver {
    public static final String EXTRA_FILE = "com.franco.tvloader.FILE";

    @Override
    @SuppressWarnings("deprecation")
    public void onReceive(Context c, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999);
        String path = intent.getStringExtra(EXTRA_FILE);
        switch (status) {
            case PackageInstaller.STATUS_PENDING_USER_ACTION: {
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        c.startActivity(confirm);
                    } catch (Exception e) {
                        Toast.makeText(c, "No se pudo mostrar el instalador", Toast.LENGTH_LONG).show();
                    }
                }
                break;
            }
            case PackageInstaller.STATUS_SUCCESS: {
                String pkg = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME);
                File apk = path == null ? null : new File(path);
                Toast.makeText(c, "✔ App instalada", Toast.LENGTH_LONG).show();
                if (apk != null && new Prefs(c).deleteAfterInstall() && apk.delete()) {
                    Toast.makeText(c, "APK eliminado para liberar espacio", Toast.LENGTH_SHORT).show();
                }
                Installer.Listener l = Installer.listener;
                if (l != null) l.onInstalled(pkg, apk);
                break;
            }
            case PackageInstaller.STATUS_FAILURE_ABORTED:
                Toast.makeText(c, "Instalación cancelada", Toast.LENGTH_SHORT).show();
                break;
            case PackageInstaller.STATUS_FAILURE_CONFLICT:
                Toast.makeText(c, "Conflicto: ya hay una versión firmada con otra llave. Desinstálala primero.", Toast.LENGTH_LONG).show();
                break;
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE:
                Toast.makeText(c, "Esta app no es compatible con este dispositivo", Toast.LENGTH_LONG).show();
                break;
            case PackageInstaller.STATUS_FAILURE_STORAGE:
                Toast.makeText(c, "No hay espacio suficiente", Toast.LENGTH_LONG).show();
                break;
            case PackageInstaller.STATUS_FAILURE_INVALID:
                Toast.makeText(c, "El APK está dañado o incompleto", Toast.LENGTH_LONG).show();
                break;
            default: {
                String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                Toast.makeText(c, "Error al instalar" + (msg != null ? ": " + msg : ""), Toast.LENGTH_LONG).show();
            }
        }
    }
}
