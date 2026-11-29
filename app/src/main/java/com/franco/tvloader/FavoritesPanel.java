package com.franco.tvloader;

import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Favoritos e historial reciente. */
final class FavoritesPanel extends Panel {
    private final LinearLayout list, actions;
    private final TextView subtitle;
    private View firstRow;

    FavoritesPanel(MainActivity a) {
        super(a, R.layout.panel_list);
        ((TextView) root.findViewById(R.id.listTitle)).setText("Favoritos");
        subtitle = root.findViewById(R.id.listSubtitle);
        subtitle.setText(Prefs.isTv(a) ? "Mantén pulsado OK sobre un elemento para ver más opciones"
                : "Mantén pulsado un elemento para ver más opciones");
        list = root.findViewById(R.id.list);
        actions = root.findViewById(R.id.listActions);
        View clear = Ui.actionButton(a, actions, R.drawable.ic_delete, "Borrar historial", Sheet.NORMAL);
        clear.setOnClickListener(v -> a.sheet.open(R.drawable.ic_history, Ui.BLUE, "¿Borrar el historial?",
                        "Se borrarán las páginas y los códigos recientes. Tus favoritos se mantienen.")
                .buttons(false,
                        new Sheet.Btn("Cancelar", R.drawable.ic_close, Sheet.NORMAL, null),
                        new Sheet.Btn("Borrar", R.drawable.ic_delete, Sheet.DANGER, () -> {
                            a.prefs.clearHistory();
                            refresh();
                            a.toast("Historial borrado");
                        })));
        actions.addView(clear);
        if (a.isCompact()) {
            LinearLayout header = root.findViewById(R.id.listHeader);
            header.setOrientation(LinearLayout.VERTICAL);
            header.setGravity(android.view.Gravity.START);
            ((LinearLayout.LayoutParams) header.getChildAt(0).getLayoutParams()).width = LinearLayout.LayoutParams.MATCH_PARENT;
            ((LinearLayout.LayoutParams) header.getChildAt(0).getLayoutParams()).weight = 0;
            ((LinearLayout.LayoutParams) actions.getLayoutParams()).topMargin = Ui.dp(a, 14);
        }
    }

    @Override
    void onShow() {
        refresh();
    }

    void refresh() {
        list.removeAllViews();
        firstRow = null;
        List<String> favs = a.prefs.favorites();
        List<String> recents = a.prefs.recents();
        section("Favoritos");
        if (favs.isEmpty()) {
            hintRow("Pulsa la estrella en el navegador para guardar una página aquí.");
        }
        for (String u : favs) addRow(u, true);
        section("Visitados recientemente");
        if (recents.isEmpty()) hintRow("Todavía no has visitado ninguna página.");
        for (String u : recents) addRow(u, false);
    }

    private void section(String title) {
        TextView h = (TextView) LayoutInflater.from(a).inflate(R.layout.section_header, list, false);
        h.setText(title);
        list.addView(h);
    }

    private void hintRow(String text) {
        TextView t = new TextView(a);
        t.setText(text);
        t.setTextSize(15);
        t.setTextColor(Ui.FAINT);
        t.setPadding(Ui.dp(a, 4), 0, 0, Ui.dp(a, 8));
        list.addView(t);
    }

    private void addRow(String url, boolean fav) {
        String title = url.replaceFirst("^https?://(www\\.)?", "").replaceFirst("/$", "");
        View row = Ui.row(a, list, fav ? R.drawable.ic_star : R.drawable.ic_history,
                fav ? Ui.AMBER : Ui.BLUE, title, url, null);
        row.setOnClickListener(v -> a.openSmart(url));
        row.setOnLongClickListener(v -> { options(url, fav); return true; });
        list.addView(row);
        if (firstRow == null) firstRow = row;
    }

    private void options(String url, boolean fav) {
        a.sheet.open(fav ? R.drawable.ic_star : R.drawable.ic_history, fav ? Ui.AMBER : Ui.BLUE,
                        url.replaceFirst("^https?://(www\\.)?", ""), url)
                .buttons(true,
                        new Sheet.Btn("Abrir", R.drawable.ic_open, Sheet.PRIMARY, () -> a.openSmart(url)),
                        new Sheet.Btn("Descargar directo", R.drawable.ic_download, Sheet.NORMAL,
                                () -> a.downloads.start(url, null, null, null, null)),
                        fav ? new Sheet.Btn("Quitar de favoritos", R.drawable.ic_delete, Sheet.DANGER, () -> {
                            a.prefs.removeFavorite(url);
                            refresh();
                        }) : new Sheet.Btn("Añadir a favoritos", R.drawable.ic_star, Sheet.NORMAL, () -> {
                            if (!a.prefs.isFavorite(url)) a.prefs.toggleFavorite(url);
                            refresh();
                        }),
                        new Sheet.Btn("Cancelar", R.drawable.ic_close, Sheet.NORMAL, null));
    }

    @Override
    View defaultFocus() {
        return firstRow != null ? firstRow : actions.getChildAt(0);
    }
}
