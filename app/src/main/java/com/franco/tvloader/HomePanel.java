package com.franco.tvloader;

import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;
import java.util.List;

/** Inicio: teclado numérico para códigos, barra de direcciones, códigos recientes y favoritos. */
final class HomePanel extends Panel {
    private static final int MAX_CODE = 10;
    private static final int[] KEYS = {R.id.k0, R.id.k1, R.id.k2, R.id.k3, R.id.k4,
            R.id.k5, R.id.k6, R.id.k7, R.id.k8, R.id.k9};

    private final StringBuilder code = new StringBuilder();
    private final TextView codeText, codesEmpty, favsEmpty, greeting;
    private final EditText url;
    private final LinearLayout codes, favs;

    HomePanel(MainActivity a) {
        super(a, R.layout.panel_home);
        codeText = root.findViewById(R.id.codeText);
        codesEmpty = root.findViewById(R.id.codesEmpty);
        favsEmpty = root.findViewById(R.id.favsEmpty);
        greeting = root.findViewById(R.id.greeting);
        url = root.findViewById(R.id.urlInput);
        codes = root.findViewById(R.id.recentCodes);
        favs = root.findViewById(R.id.favTiles);

        for (int i = 0; i < 10; i++) {
            final int d = i;
            View k = root.findViewById(KEYS[i]);
            k.setOnClickListener(v -> type(d));
            Ui.focus(k, 1.08f);
        }
        View del = root.findViewById(R.id.kDel);
        del.setOnClickListener(v -> backspace());
        del.setOnLongClickListener(v -> { clearCode(); return true; });
        Ui.focus(del, 1.08f);
        View go = root.findViewById(R.id.kGo);
        go.setOnClickListener(v -> goCode());
        Ui.focus(go, 1.08f);

        Ui.focus(url, 1.0f);
        url.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_GO || id == EditorInfo.IME_ACTION_DONE
                    || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN)) {
                goUrl(false);
                return true;
            }
            return false;
        });

        LinearLayout actions = root.findViewById(R.id.urlActions);
        addAction(actions, 0, "Abrir", Sheet.PRIMARY, v -> goUrl(false), true);
        addAction(actions, R.drawable.ic_download, "Descargar", Sheet.NORMAL, v -> goUrl(true), false);

        if (a.isNarrow()) {
            ((LinearLayout) root.findViewById(R.id.homeRow)).setOrientation(LinearLayout.VERTICAL);
            root.findViewById(R.id.homeGap).getLayoutParams().height = Ui.dp(a, 16);
            for (int id : new int[]{R.id.cardCode, R.id.cardUrl}) {
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) root.findViewById(id).getLayoutParams();
                lp.width = LinearLayout.LayoutParams.MATCH_PARENT;
                lp.weight = 0;
            }
            if (a.isCompact()) root.findViewById(R.id.clock).setVisibility(View.GONE);
        }
        if (!Prefs.isTv(a)) root.findViewById(R.id.codeRemoteHint).setVisibility(View.GONE);
        if (!Prefs.isTv(a) && !a.isNarrow() && a.contentWidthDp() < 820) {
            // Dos columnas en poco espacio: tarjeta del código un poco más estrecha.
            root.findViewById(R.id.cardCode).getLayoutParams().width = Ui.dp(a, 270);
        }
        Ui.unfocusableScrolls(root);
        updateCode();
    }

    private void addAction(LinearLayout box, int icon, String label, int style, View.OnClickListener l, boolean gap) {
        View b = Ui.actionButton(a, box, icon, label, style);
        Ui.compact(b);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(a, 54), 1f);
        if (gap) lp.rightMargin = Ui.dp(a, 10);
        box.addView(b, lp);
    }

    private void type(int d) {
        if (code.length() >= MAX_CODE) return;
        code.append(d);
        updateCode();
    }

    private void backspace() {
        if (code.length() > 0) code.setLength(code.length() - 1);
        updateCode();
    }

    void clearCode() {
        code.setLength(0);
        updateCode();
    }

    private void updateCode() {
        if (code.length() == 0) {
            codeText.setText("•••••");
            codeText.setTextColor(Ui.FAINT);
        } else {
            codeText.setText(code);
            codeText.setTextColor(Ui.TEXT);
        }
        fitCode();
    }

    /** Ajusta el tamaño de los números para que siempre quepan en el recuadro. */
    private void fitCode() {
        codeText.post(() -> {
            float avail = codeText.getWidth() - codeText.getPaddingLeft() - codeText.getPaddingRight();
            if (avail <= 0) return;
            float sp = 34;
            float density = a.getResources().getDisplayMetrics().scaledDensity;
            codeText.setTextSize(sp);
            while (sp > 16 && codeText.getPaint().measureText(codeText.getText().toString())
                    + codeText.getText().length() * 0.12f * sp * density > avail) {
                sp -= 2;
                codeText.setTextSize(sp);
            }
        });
    }

    private void goCode() {
        if (code.length() == 0) {
            if (url.getText().toString().trim().length() > 0) goUrl(false);
            else a.toast("Escribe un código con el teclado numérico");
            return;
        }
        CodeResolver.handle(a, code.toString());
    }

    private void goUrl(boolean direct) {
        String t = url.getText().toString().trim();
        if (t.isEmpty()) {
            a.toast("Escribe primero una dirección");
            url.requestFocus();
            return;
        }
        hideKeyboard();
        if (direct) {
            String u = Util.normalize(t);
            if (u != null) a.downloads.start(u, null, null, null, null);
        } else {
            a.openSmart(t);
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) a.getSystemService(MainActivity.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(url.getWindowToken(), 0);
    }

    String code() {
        return code.toString();
    }

    void setCode(String c) {
        code.setLength(0);
        if (c != null) code.append(c);
        updateCode();
    }

    void setUrl(String s) {
        url.setText(s);
    }

    @Override
    void onShow() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        greeting.setText(h < 12 ? "Buenos días" : h < 19 ? "Buenas tardes" : "Buenas noches");
        refresh();
    }

    void refresh() {
        LayoutInflater inf = a.getLayoutInflater();
        codes.removeAllViews();
        List<String> recent = a.prefs.recentCodes();
        for (String c : recent) {
            TextView chip = (TextView) inf.inflate(R.layout.chip, codes, false);
            chip.setText(c);
            chip.setOnClickListener(v -> {
                code.setLength(0);
                code.append(c);
                updateCode();
                CodeResolver.handle(a, c);
            });
            Ui.focus(chip, 1.08f);
            codes.addView(chip);
        }
        codesEmpty.setVisibility(recent.isEmpty() ? View.VISIBLE : View.GONE);

        favs.removeAllViews();
        List<String> list = a.prefs.favorites();
        for (int i = 0; i < Math.min(12, list.size()); i++) {
            String u = list.get(i);
            View t = inf.inflate(R.layout.fav_tile, favs, false);
            android.net.Uri uri = android.net.Uri.parse(u);
            String host = uri.getHost() == null ? u : uri.getHost().replaceFirst("^www\\.", "");
            ((TextView) t.findViewById(R.id.tileTitle)).setText(host);
            String path = uri.getPath() == null || uri.getPath().equals("/") ? "Página principal" : uri.getPath();
            ((TextView) t.findViewById(R.id.tileSub)).setText(path);
            t.setOnClickListener(v -> a.openSmart(u));
            Ui.focus(t, 1.06f);
            favs.addView(t);
        }
        favsEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
    }

    @Override
    boolean onKey(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN || a.getCurrentFocus() instanceof EditText) return false;
        int k = e.getKeyCode();
        if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) { type(k - KeyEvent.KEYCODE_0); return true; }
        if (k >= KeyEvent.KEYCODE_NUMPAD_0 && k <= KeyEvent.KEYCODE_NUMPAD_9) { type(k - KeyEvent.KEYCODE_NUMPAD_0); return true; }
        if (k == KeyEvent.KEYCODE_DEL) { backspace(); return true; }
        return false;
    }

    @Override
    View defaultFocus() {
        return root.findViewById(code.length() > 0 ? R.id.kGo : R.id.k1);
    }
}
