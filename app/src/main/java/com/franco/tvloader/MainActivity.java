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
    private View bottomBar;
    private ProgressBar bottomProgress;
    private View navDownload;
    private TextView navDownloadText;
    private ProgressBar navDownloadBar;
    private long lastBack;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        prefs = new Prefs(this);
        Net.init(this);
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

        bottomBar = findViewById(R.id.bottomBar);
        bottomProgress = findViewById(R.id.bottomProgress);
        // Celular: barra inferior. Tablet: menú lateral de íconos. TV / pantalla grande: menú completo.
        boolean phone = isCompact();
        LinearLayout nav = findViewById(phone ? R.id.bottomNav : R.id.navList);
        int layout = phone ? R.layout.nav_item_bottom : R.layout.nav_item;
        addNav(nav, layout, R.drawable.ic_home, "Inicio", home);
        addNav(nav, layout, R.drawable.ic_globe, "Navegador", browser);
        addNav(nav, layout, R.drawable.ic_folder, phone ? "Archivos" : "Mis archivos", files);
        addNav(nav, layout, R.drawable.ic_star, "Favoritos", favorites);
        addNav(nav, layout, R.drawable.ic_settings, "Ajustes", settings);
        if (phone) {
            sidebar.setVisibility(View.GONE);
            bottomBar.setVisibility(View.VISIBLE);
        }

        navDownload = findViewById(R.id.navDownload);
        navDownloadText = findViewById(R.id.navDownloadText);
        navDownloadBar = findViewById(R.id.navDownloadBar);
        navDownload.setOnClickListener(v -> downloads.reopen());
        Ui.focus(navDownload, 1.03f);

        try {
            ((TextView) findViewById(R.id.navVersion)).setText("Versión "
                    + getPackageManager().getPackageInfo(getPackageName(), 0).versionName);
        } catch (Exception ignored) { }

        if (isRail()) {
            // Tablet: menú lateral compacto solo con íconos.
            ViewGroup.LayoutParams lp = sidebar.getLayoutParams();
            lp.width = Ui.dp(this, 84);
            sidebar.setPadding(Ui.dp(this, 12), Ui.dp(this, 24), Ui.dp(this, 12), Ui.dp(this, 16));
            findViewById(R.id.brandText).setVisibility(View.GONE);
            findViewById(R.id.navVersion).setVisibility(View.GONE);
            for (View v : navItems) v.findViewById(R.id.navLabel).setVisibility(View.GONE);
        }
        if (!isCompact() && getResources().getConfiguration().screenHeightDp < 520) {
            // Pantalla baja (celular en horizontal): menú lateral más apretado para que quepan todas las secciones.
            findViewById(R.id.brand).setVisibility(View.GONE);
            findViewById(R.id.navVersion).setVisibility(View.GONE);
            sidebar.setPadding(sidebar.getPaddingLeft(), Ui.dp(this, 10), sidebar.getPaddingRight(), Ui.dp(this, 8));
            for (View v : navItems) {
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
                lp.height = Ui.dp(this, 48);
                lp.bottomMargin = Ui.dp(this, 4);
            }
        }

        // Al entrar al menú lateral desde el contenido, el foco cae en la sección actual.
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener((oldF, newF) -> {
            if (newF == null || current == null || !isInside(newF, sidebar) || (oldF != null && isInside(oldF, sidebar))) return;
            int idx = navPanels.indexOf(current);
            if (idx >= 0 && newF != navItems.get(idx) && navItems.get(idx).isShown()) navItems.get(idx).requestFocus();
        });

        Ui.unfocusableScrolls(content);
        Ui.unfocusableScrolls(findViewById(R.id.sheetRoot));
        Installer.listener = this;

        // Al girar la pantalla la actividad se recrea: recuperamos dónde estaba la persona.
        Panel start = home;
        if (b != null) {
            Bundle web = b.getBundle("web");
            if (web != null) browser.restore(web);
            home.setCode(b.getString("code", ""));
            int idx = b.getInt("panel", 0);
            if (idx >= 0 && idx < navPanels.size()) start = navPanels.get(idx);
        }
        Downloader running = Downloader.current();
        if (running != null) downloads.attach(running);
        show(start, true);
        if (b == null) {
            handleIntent(getIntent());
            afterUpdateCleanup();
            maybeCheckForUpdate(true);
        }
    }

    /** Si la app acaba de actualizarse, lo dice y borra el APK de la actualización. */
    private void afterUpdateCleanup() {
        long now = Updater.installedCode(this);
        long before = prefs.lastRunVersion();
        prefs.setLastRunVersion(now);
        String path = prefs.updateFile();
        if (before > 0 && now > before) {
            if (path != null) new File(path).delete();
            prefs.setUpdateFile(null);
            content.postDelayed(() -> toast("TVLoader se actualizó a la versión " + Updater.installedName(this)), 900);
        }
    }

    /** Busca actualizaciones al abrir la app y, si sigue abierta, como mucho cada 3 horas. */
    private void maybeCheckForUpdate(boolean coldStart) {
        if (!prefs.autoUpdate()) return;
        long since = System.currentTimeMillis() - prefs.lastUpdateCheck();
        if (!coldStart && since < 3 * 3600 * 1000L) return;
        content.postDelayed(() -> {
            if (!sheet.isShowing()) Updater.check(this, false);
        }, 2500);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("panel", navPanels.indexOf(current));
        out.putString("code", home.code());
        Bundle web = new Bundle();
        browser.save(web);
        out.putBundle("web", web);
    }

    private static boolean isInside(View v, View parent) {
        for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent()) if (p == parent) return true;
        return v == parent;
    }

    /** Celular (ancho menor a 600dp): barra inferior y una sola columna. */
    boolean isCompact() {
        return getResources().getConfiguration().screenWidthDp < 600;
    }

    /** Tablet (600–899dp): menú lateral solo con íconos. */
    boolean isRail() {
        int w = getResources().getConfiguration().screenWidthDp;
        return w >= 600 && w < 900;
    }

    /** Ancho útil del contenido, descontando el menú. */
    int contentWidthDp() {
        int w = getResources().getConfiguration().screenWidthDp;
        return isCompact() ? w : w - (isRail() ? 84 : 216);
    }

    /** Si las tarjetas del inicio van una debajo de otra. */
    boolean isNarrow() {
        return contentWidthDp() < 640;
    }

    private void addNav(LinearLayout nav, int layout, int icon, String label, Panel p) {
        View item = getLayoutInflater().inflate(layout, nav, false);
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
        if (isCompact()) bottomBar.setVisibility(p.fullscreen() ? View.GONE : View.VISIBLE);
        else sidebar.setVisibility(p.fullscreen() ? View.GONE : View.VISIBLE);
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
        ((ViewGroup) bottomBar).setDescendantFocusability(mode);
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
        navDownload.setVisibility(running && !isRail() && !isCompact() ? View.VISIBLE : View.GONE);
        bottomProgress.setVisibility(running && isCompact() ? View.VISIBLE : View.GONE);
        if (running && isCompact()) {
            bottomProgress.setIndeterminate(d.total <= 0);
            if (d.total > 0) bottomProgress.setProgress((int) (d.done * 1000 / d.total));
        }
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
        } else {
            String panel = i.getStringExtra("panel");
            if (panel != null) {
                int k = java.util.Arrays.asList("home", "browser", "files", "favorites", "settings").indexOf(panel);
                if (k >= 0) show(navPanels.get(k), true);
            }
            String open = i.getStringExtra("open");
            if (open != null) openSmart(open);
            if (i.getBooleanExtra("check_update", false)) Updater.check(this, true);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Installer.listener = this;
        if (current != null && current != browser) current.onShow();
        resumePendingInstall();
        maybeCheckForUpdate(false);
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
