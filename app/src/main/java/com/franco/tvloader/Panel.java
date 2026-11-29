package com.franco.tvloader;

import android.view.KeyEvent;
import android.view.View;

/** Una sección de la app (Inicio, Navegador, Archivos…) que vive dentro de la pantalla principal. */
abstract class Panel {
    final MainActivity a;
    final View root;

    Panel(MainActivity a, int layout) {
        this.a = a;
        root = a.getLayoutInflater().inflate(layout, a.content, false);
        root.setVisibility(View.GONE);
        a.content.addView(root);
    }

    void onShow() { }

    void onHide() { }

    /** true si el panel gestionó la tecla Atrás. */
    boolean onBack() { return false; }

    /** true si el panel gestionó la tecla. */
    boolean onKey(KeyEvent e) { return false; }

    /** Si es true, se oculta el menú lateral para dar toda la pantalla. */
    boolean fullscreen() { return false; }

    abstract View defaultFocus();
}
