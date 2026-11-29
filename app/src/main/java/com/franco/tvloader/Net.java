package com.franco.tvloader;

import android.content.Context;
import android.os.Build;

import java.io.InputStream;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;

/** Prepara la red según el aparato: certificados extra en Android antiguo y DNS seguro. */
final class Net {
    private Net() { }

    private static boolean done;

    static synchronized void init(Context c) {
        HttpCore.alwaysSecureDns = new Prefs(c).secureDnsAlways();
        if (done) return;
        done = true;
        List<X509Certificate> roots = new ArrayList<>();
        // Android 7.1 y anteriores no confían en los certificados actuales de Let's Encrypt.
        if (Build.VERSION.SDK_INT < 25) {
            for (int id : new int[]{R.raw.isrg_root_x1, R.raw.isrg_root_x2}) {
                try (InputStream in = c.getResources().openRawResource(id)) {
                    roots.add((X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(in));
                } catch (Exception ignored) { }
            }
        }
        HttpCore.init(roots);
    }
}
