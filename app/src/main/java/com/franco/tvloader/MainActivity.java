package com.franco.tvloader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pantalla de inicio: escribir una dirección, favoritos y recientes. */
public class MainActivity extends Activity {
    private Prefs prefs;
    private EditText input;
    private LinearLayout favList, recentList;
    private TextView favEmpty;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        prefs = new Prefs(this);
        input = findViewById(R.id.urlInput);
        favList = findViewById(R.id.favList);
        recentList = findViewById(R.id.recentList);
        favEmpty = findViewById(R.id.favEmpty);

        findViewById(R.id.btnGo).setOnClickListener(v -> go(false));
        findViewById(R.id.btnDownload).setOnClickListener(v -> go(true));
        findViewById(R.id.btnBrowser).setOnClickListener(v -> openBrowser(prefs.homePage()));
        findViewById(R.id.btnFiles).setOnClickListener(v -> startActivity(new Intent(this, FilesActivity.class)));
        findViewById(R.id.btnSettings).setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));

        input.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_GO || id == EditorInfo.IME_ACTION_DONE
                    || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN)) {
                go(false);
                return true;
            }
            return false;
        });

        // En TV empezamos con el foco en el botón "Ir" para no abrir el teclado sin querer.
        if (Prefs.isTv(this)) findViewById(R.id.btnGo).requestFocus();
        handleShare(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleShare(intent);
    }

    private void handleShare(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return;
        String text = i.getStringExtra(Intent.EXTRA_TEXT);
        if (text == null) return;
        Matcher m = Pattern.compile("(https?://\\S+)").matcher(text);
        input.setText(m.find() ? m.group(1) : text.trim());
    }

    @Override
    protected void onResume() {
        super.onResume();
        renderList(favList, prefs.favorites(), true);
        renderList(recentList, prefs.recents(), false);
        renderCodes();
        favEmpty.setVisibility(prefs.favorites().isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void go(boolean forceDownload) {
        hideKeyboard();
        if (CodeResolver.handle(this, input.getText().toString())) return;
        String url = Util.normalize(input.getText().toString());
        if (url == null) {
            Toast.makeText(this, "Escribe una dirección primero", Toast.LENGTH_SHORT).show();
            input.requestFocus();
            return;
        }
        hideKeyboard();
        prefs.addRecent(url);
        if (forceDownload || Util.looksLikeFile(url)) {
            startActivity(new Intent(this, DownloadActivity.class).putExtra(DownloadActivity.EXTRA_URL, url));
        } else {
            openBrowser(url);
        }
    }

    private void openBrowser(String url) {
        startActivity(new Intent(this, BrowserActivity.class).putExtra(BrowserActivity.EXTRA_URL, url));
    }

    private void open(String url) {
        if (CodeResolver.handle(this, url)) return;
        if (Util.looksLikeFile(url)) {
            startActivity(new Intent(this, DownloadActivity.class).putExtra(DownloadActivity.EXTRA_URL, url));
        } else {
            openBrowser(url);
        }
    }

    private void renderCodes() {
        LinearLayout box = findViewById(R.id.codeList);
        box.removeAllViews();
        List<String> codes = prefs.recentCodes();
        findViewById(R.id.codeTitle).setVisibility(codes.isEmpty() ? View.GONE : View.VISIBLE);
        float d = getResources().getDisplayMetrics().density;
        for (String code : codes) {
            android.widget.Button b = new android.widget.Button(this, null, 0, R.style.Btn);
            b.setText(code);
            b.setOnClickListener(v -> CodeResolver.handle(this, code));
            b.setOnLongClickListener(v -> { input.setText(code); input.requestFocus(); return true; });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = (int) (10 * d);
            box.addView(b, lp);
        }
    }

    private void renderList(LinearLayout box, List<String> urls, boolean favs) {
        box.removeAllViews();
        LayoutInflater inf = LayoutInflater.from(this);
        for (String url : urls) {
            View row = inf.inflate(R.layout.row_item, box, false);
            ((TextView) row.findViewById(R.id.rowIcon)).setText(favs ? "★" : "🕘");
            ((TextView) row.findViewById(R.id.rowTitle)).setText(url.replaceFirst("^https?://(www\\.)?", ""));
            ((TextView) row.findViewById(R.id.rowSub)).setText(url);
            row.setFocusable(true);
            row.setClickable(true);
            row.setOnClickListener(v -> open(url));
            row.setOnLongClickListener(v -> {
                rowMenu(url, favs);
                return true;
            });
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) row.getLayoutParams();
            lp.bottomMargin = (int) (8 * getResources().getDisplayMetrics().density);
            box.addView(row, lp);
        }
    }

    private void rowMenu(String url, boolean fav) {
        String[] opts = fav
                ? new String[]{"Abrir en el navegador", "Descargar directo", "Copiar a la barra", "Quitar de favoritos"}
                : new String[]{"Abrir en el navegador", "Descargar directo", "Copiar a la barra", "Añadir a favoritos"};
        new AlertDialog.Builder(this).setTitle(url).setItems(opts, (d, w) -> {
            switch (w) {
                case 0: openBrowser(url); break;
                case 1: startActivity(new Intent(this, DownloadActivity.class).putExtra(DownloadActivity.EXTRA_URL, url)); break;
                case 2: input.setText(url); input.requestFocus(); break;
                case 3:
                    if (fav) prefs.removeFavorite(url);
                    else if (!prefs.isFavorite(url)) prefs.toggleFavorite(url);
                    onResume();
                    break;
            }
        }).show();
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
    }
}
