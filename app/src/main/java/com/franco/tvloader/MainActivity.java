package com.franco.tvloader;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pantalla única de la app: menú lateral + paneles. Todo (códigos, navegador,
 * descargas, instalación) ocurre aquí dentro, sin saltar a otras pantallas.
 */
public class MainActivity extends Activity implements Installer.Listener {
    Prefs prefs;
    Sheet sheet;
    DownloadController downloads;
    FrameLayout content;

    HomePanel home;
    BrowserPanel browser;
    FilesPanel files;
    FavoritesPanel favorites;
    SettingsPanel settings;

    private Panel current;
    private LinearLayout sidebar;
    private final List<View> navItems = new ArrayList<>();
    private final List<Panel> navPanels = new ArrayList<>();
    private TextView snack;
    private final Runnable hideSnack = () -> snack.animate().alpha(0f).translationY(20f).setDuration(200)
            .withEndAction(() -> snack.setVisibility(View.GONE)).start();
    private View navDownload;
    private TextView navDownloadText;
    private ProgressBar navDownloadBar;
    private long lastBack;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        prefs = new Prefs(this);
        content = findViewById(R.id.content);
        sidebar = findViewById(R.id.sidebar);
        snack = findViewById(R.id.snack);
        sheet = new Sheet(this);
        downloads = new DownloadController(this);

        home = new HomePanel(this);
        browser = new BrowserPanel(this);
        files = new FilesPanel(this);
        favorites = new FavoritesPanel(this);
        settings = new SettingsPanel(this);

        LinearLayout nav = findViewById(R.id.navList);
        addNav(nav, R.drawable.ic_home, "Inicio", home);
        addNav(nav, R.drawable.ic_globe, "Navegador", browser);
        addNav(nav, R.drawable.ic_folder, "Mis archivos", files);
        addNav(nav, R.drawable.ic_star, "Favoritos", favorites);
        addNav(nav, R.drawable.ic_settings, "Ajustes", settings);

        navDownload = findViewById(R.id.navDownload);
        navDownloadText = findViewById(R.id.navDownloadText);
        navDownloadBar = findViewById(R.id.navDownloadBar);
        navDownload.setOnClickListener(v -> downloads.reopen());
        Ui.focus(navDownload, 1.03f);

        try {
            ((TextView) findViewById(R.id.navVersion)).setText("Versión "
                    + getPackageManager().getPackageInfo(getPackageName(), 0).versionName);
        } catch (Exception ignored) { }

        if (isNarrow()) {
            // Celular: menú compacto solo con íconos.
            ViewGroup.LayoutParams lp = sidebar.getLayoutParams();
            lp.width = Ui.dp(this, 76);
            sidebar.setPadding(Ui.dp(this, 10), Ui.dp(this, 24), Ui.dp(this, 10), Ui.dp(this, 16));
            findViewById(R.id.brandText).setVisibility(View.GONE);
            findViewById(R.id.navVersion).setVisibility(View.GONE);
            for (View v : navItems) v.findViewById(R.id.navLabel).setVisibility(View.GONE);
        }

        // Al entrar al menú lateral desde el contenido, el foco cae en la sección actual.
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener((oldF, newF) -> {
            if (newF == null || current == null || !isInside(newF, sidebar) || (oldF != null && isInside(oldF, sidebar))) return;
            int idx = navPanels.indexOf(current);
            if (idx >= 0 && newF != navItems.get(idx) && navItems.get(idx).isShown()) navItems.get(idx).requestFocus();
        });

        Ui.unfocusableScrolls(content);
        Installer.listener = this;
        show(home, true);
        handleIntent(getIntent());
    }

    private static boolean isInside(View v, View parent) {
        for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent()) if (p == parent) return true;
        return v == parent;
    }

    boolean isNarrow() {
        return getResources().getConfiguration().screenWidthDp < 720;
    }

    private void addNav(LinearLayout nav, int icon, String label, Panel p) {
        View item = getLayoutInflater().inflate(R.layout.nav_item, nav, false);
        ((ImageView) item.findViewById(R.id.navIcon)).setImageResource(icon);
        ((TextView) item.findViewById(R.id.navLabel)).setText(label);
        item.setContentDescription(label);
        item.setOnClickListener(v -> show(p, true));
        nav.addView(item);
        navItems.add(item);
        navPanels.add(p);
    }

    // ---------- navegación entre paneles ----------

    void show(Panel p, boolean focus) {
        if (current == p) {
            if (focus) focusCurrentPanel();
            return;
        }
        if (current != null) {
            current.onHide();
            current.root.setVisibility(View.GONE);
        }
        current = p;
        sidebar.setVisibility(p.fullscreen() ? View.GONE : View.VISIBLE);
        for (int i = 0; i < navItems.size(); i++) navItems.get(i).setActivated(navPanels.get(i) == p);
        p.root.setVisibility(View.VISIBLE);
        Ui.fadeIn(p.root);
        p.onShow();
        if (focus || p.fullscreen()) p.root.post(this::focusCurrentPanel);
        else p.root.post(() -> {
            View f = p.defaultFocus();
            if (f != null && getCurrentFocus() == null) f.requestFocus();
        });
    }

    void showHome() {
        show(home, true);
    }

    void focusCurrentPanel() {
        if (current == null) return;
        View f = current.defaultFocus();
        if (f != null) f.requestFocus();
        else if (!current.fullscreen() && !navItems.isEmpty()) navItems.get(navPanels.indexOf(current)).requestFocus();
    }

    void setBackgroundFocusBlocked(boolean blocked) {
        int mode = blocked ? ViewGroup.FOCUS_BLOCK_DESCENDANTS : ViewGroup.FOCUS_AFTER_DESCENDANTS;
        sidebar.setDescendantFocusability(mode);
        content.setDescendantFocusability(mode);
    }

    /** Abre el navegador integrado; con url == null continúa donde estaba. */
    void openBrowser(String url) {
        if (url != null) browser.load(url, current != browser);
        show(browser, true);
    }

    /** Decide qué hacer con lo que escribió la persona: código, archivo o página. */
    void openSmart(String input) {
        if (input == null || input.trim().isEmpty()) return;
        if (CodeResolver.handle(this, input)) return;
        String url = Util.normalize(input);
        if (url == null) return;
        prefs.addRecent(url);
        if (Util.looksLikeFile(url)) downloads.start(url, null, null, null, null);
        else openBrowser(url);
    }

    void codeResolved() {
        home.clearCode();
        home.refresh();
    }

    void filesChanged() {
        if (current == files) files.refresh();
    }

    void updateDownloadIndicator(Downloader d) {
        boolean running = d.state == Downloader.State.RUNNING;
        navDownload.setVisibility(running && !isNarrow() ? View.VISIBLE : View.GONE);
        if (!running) return;
        if (d.total > 0) {
            navDownloadBar.setIndeterminate(false);
            navDownloadBar.setProgress((int) (d.done * 1000 / d.total));
            navDownloadText.setText("Descargando " + (d.done * 100 / d.total) + "%");
        } else {
            navDownloadBar.setIndeterminate(true);
            navDownloadText.setText("Descargando " + Util.size(d.done));
        }
    }

    // ---------- avisos ----------

    void toast(String msg) {
        snack.removeCallbacks(hideSnack);
        snack.setText(msg);
        if (snack.getVisibility() != View.VISIBLE) {
            snack.setAlpha(0f);
            snack.setTranslationY(20f);
            snack.setVisibility(View.VISIBLE);
        }
        snack.animate().alpha(1f).translationY(0f).setDuration(200).start();
        snack.postDelayed(hideSnack, Math.max(2200, msg.length() * 55L));
    }

    @Override
    public void onInstalled(String pkg, File apk) {
        runOnUiThread(() -> {
            filesChanged();
            boolean exists = apk != null && apk.exists();
            sheet.open(R.drawable.ic_check, Ui.ACCENT, "App instalada", "Ya puedes abrirla desde aquí o desde el inicio de tu TV.")
                    .buttons(false,
                            pkg != null ? new Sheet.Btn("Abrir app", R.drawable.ic_open, Sheet.PRIMARY, () -> {
                                if (!Installer.launch(this, pkg)) toast("Esta app no tiene pantalla de inicio");
                            }) : null,
                            exists ? new Sheet.Btn("Borrar APK", R.drawable.ic_delete, Sheet.DANGER, () -> {
                                if (apk.delete()) toast("APK eliminado");
                                filesChanged();
                            }) : null,
                            new Sheet.Btn("Listo", R.drawable.ic_check, Sheet.NORMAL, null));
        });
    }

    @Override
    public void onInstallMessage(String message) {
        runOnUiThread(() -> toast(message));
    }

    // ---------- teclas y ciclo de vida ----------

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (!sheet.isShowing() && current != null && current.onKey(e)) return true;
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void onBackPressed() {
        if (sheet.isShowing()) {
            sheet.cancel();
            return;
        }
        if (current != null && current.onBack()) return;
        if (current != home) {
            showHome();
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastBack < 2200) {
            super.onBackPressed();
        } else {
            lastBack = now;
            toast("Pulsa Atrás otra vez para salir");
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent i) {
        if (i == null) return;
        if (Intent.ACTION_SEND.equals(i.getAction())) {
            String text = i.getStringExtra(Intent.EXTRA_TEXT);
            if (text == null) return;
            Matcher m = Pattern.compile("(https?://\\S+)").matcher(text);
            String link = m.find() ? m.group(1) : text.trim();
            show(home, true);
            home.setUrl(link);
        } else if (Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null) {
            openSmart(i.getData().toString());
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Installer.listener = this;
        if (current != null && current != browser) current.onShow();
        resumePendingInstall();
    }

    /** Si la persona acaba de conceder el permiso, seguimos con la instalación que quedó pendiente. */
    private void resumePendingInstall() {
        String path = prefs.pendingInstall();
        if (path == null) return;
        File f = new File(path);
        boolean fresh = System.currentTimeMillis() - prefs.pendingInstallAt() < 30 * 60 * 1000L;
        if (!f.exists() || !fresh) {
            prefs.setPendingInstall(null);
            return;
        }
        if (!Installer.canInstall(this)) return;
        prefs.setPendingInstall(null);
        content.postDelayed(() -> {
            toast("Permiso concedido. Instalando " + f.getName() + "…");
            Installer.install(this, f);
        }, 500);
    }

    @Override
    protected void onPause() {
        super.onPause();
        android.webkit.CookieManager.getInstance().flush();
    }

    @Override
    protected void onDestroy() {
        downloads.detach();
        if (Installer.listener == this) Installer.listener = null;
        browser.destroy();
        super.onDestroy();
    }
}
