package com.franco.tvloader;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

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
                        Installer.message(c, "No se pudo mostrar el instalador");
                    }
                }
                break;
            }
            case PackageInstaller.STATUS_SUCCESS: {
                String pkg = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME);
                File apk = path == null ? null : new File(path);
                
                if (apk != null && new Prefs(c).deleteAfterInstall() && apk.delete()) {
                    Installer.message(c, "APK eliminado para liberar espacio");
                }
                Installer.Listener l = Installer.listener;
                if (l != null) l.onInstalled(pkg, apk);
                else android.widget.Toast.makeText(c, "App instalada", android.widget.Toast.LENGTH_LONG).show();
                break;
            }
            case PackageInstaller.STATUS_FAILURE_ABORTED:
                Installer.message(c, "Instalación cancelada");
                break;
            case PackageInstaller.STATUS_FAILURE_CONFLICT:
                Installer.message(c, "Conflicto: ya hay una versión firmada con otra llave. Desinstálala primero.");
                break;
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE:
                Installer.message(c, "Esta app no es compatible con este dispositivo");
                break;
            case PackageInstaller.STATUS_FAILURE_STORAGE:
                Installer.message(c, "No hay espacio suficiente");
                break;
            case PackageInstaller.STATUS_FAILURE_INVALID:
                Installer.message(c, "El APK está dañado o incompleto");
                break;
            default: {
                String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                Installer.message(c, "Error al instalar" + (msg != null ? ": " + msg : ""));
            }
        }
    }
}
