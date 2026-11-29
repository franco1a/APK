package com.franco.tvloader;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.URLUtil;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.Toast;

/** Navegador pensado para control remoto (con cursor) y para pantallas táctiles. */
public class BrowserActivity extends Activity {
    public static final String EXTRA_URL = "url";
    private static final String DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36";

    private Prefs prefs;
    private WebView web;
    private EditText address;
    private ProgressBar progress;
    private Button favBtn, cursorBtn;
    private ImageView cursor;
    private FrameLayout root, fullscreen;
    private View customView;
    private WebChromeClient.CustomViewCallback customCallback;

    private boolean cursorOn;
    private float cx = -1, cy = -1;
    private long touchDownTime;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_browser);
        prefs = new Prefs(this);
        root = findViewById(R.id.root);
        web = findViewById(R.id.web);
        address = findViewById(R.id.address);
        progress = findViewById(R.id.pageProgress);
        favBtn = findViewById(R.id.bFav);
        cursorBtn = findViewById(R.id.bCursor);
        cursor = findViewById(R.id.cursor);
        fullscreen = findViewById(R.id.fullscreen);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(prefs.javascript());
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportMultipleWindows(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        if (prefs.desktopMode()) s.setUserAgentString(DESKTOP_UA);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new Client());
        web.setWebChromeClient(new Chrome());
        web.setDownloadListener((url, ua, cd, mime, len) -> startDownload(url, ua, cd, mime));

        findViewById(R.id.bBack).setOnClickListener(v -> { if (web.canGoBack()) web.goBack(); });
        findViewById(R.id.bFwd).setOnClickListener(v -> { if (web.canGoForward()) web.goForward(); });
        findViewById(R.id.bReload).setOnClickListener(v -> web.reload());
        findViewById(R.id.bHome).setOnClickListener(v -> web.loadUrl(prefs.homePage()));
        favBtn.setOnClickListener(v -> {
            String u = web.getUrl();
            if (u == null) return;
            prefs.toggleFavorite(u);
            updateFav();
            Toast.makeText(this, prefs.isFavorite(u) ? "Añadido a favoritos" : "Quitado de favoritos", Toast.LENGTH_SHORT).show();
        });
        cursorBtn.setOnClickListener(v -> setCursor(!cursorOn, true));
        findViewById(R.id.bMenu).setOnClickListener(this::showMenu);

        address.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_GO || id == EditorInfo.IME_ACTION_DONE
                    || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN)) {
                String typed = address.getText().toString();
                String u = CodeResolver.codeOf(typed) != null ? null : Util.normalize(typed);
                if (u == null) CodeResolver.handle(this, typed);
                else {
                    if (Util.looksLikeFile(u)) startDownload(u, null, null, null);
                    else web.loadUrl(u);
                }
                hideKeyboard();
                web.requestFocus();
                return true;
            }
            return false;
        });

        setCursor(prefs.cursor(), false);

        String url = getIntent().getStringExtra(EXTRA_URL);
        if (url == null && getIntent().getData() != null) url = getIntent().getData().toString();
        if (b != null) web.restoreState(b);
        else web.loadUrl(url != null ? url : prefs.homePage());
        web.requestFocus();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String url = intent.getStringExtra(EXTRA_URL);
        if (url == null && intent.getData() != null) url = intent.getData().toString();
        if (url != null) web.loadUrl(url);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override protected void onPause() { super.onPause(); web.onPause(); CookieManager.getInstance().flush(); }
    @Override protected void onResume() { super.onResume(); web.onResume(); }

    @Override
    protected void onDestroy() {
        web.stopLoading();
        web.destroy();
        super.onDestroy();
    }

    public void load(String url) {
        web.loadUrl(url);
        web.requestFocus();
    }

    // ---------- descargas ----------

    private void startDownload(String url, String ua, String cd, String mime) {
        if (url.startsWith("blob:") || url.startsWith("data:")) {
            Toast.makeText(this, "Esta página genera el archivo internamente y no se puede descargar así", Toast.LENGTH_LONG).show();
            return;
        }
        String name = URLUtil.guessFileName(url, cd, mime);
        Intent i = new Intent(this, DownloadActivity.class)
                .putExtra(DownloadActivity.EXTRA_URL, url)
                .putExtra(DownloadActivity.EXTRA_UA, ua != null ? ua : web.getSettings().getUserAgentString())
                .putExtra(DownloadActivity.EXTRA_COOKIE, CookieManager.getInstance().getCookie(url))
                .putExtra(DownloadActivity.EXTRA_REFERER, web.getUrl())
                .putExtra(DownloadActivity.EXTRA_NAME, name);
        startActivity(i);
    }

    // ---------- menú ----------

    private void showMenu(View anchor) {
        PopupMenu m = new PopupMenu(this, anchor);
        m.getMenu().add(0, 1, 0, "Inicio de TVLoader");
        m.getMenu().add(0, 2, 0, "Mis archivos");
        m.getMenu().add(0, 3, 0, "Descargar la dirección actual");
        m.getMenu().add(0, 4, 0, "Acercar (zoom +)");
        m.getMenu().add(0, 5, 0, "Alejar (zoom −)");
        m.getMenu().add(0, 6, 0, prefs.desktopMode() ? "Ver versión móvil" : "Ver versión de escritorio");
        m.getMenu().add(0, 7, 0, "Ajustes");
        m.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: startActivity(new Intent(this, MainActivity.class)); break;
                case 2: startActivity(new Intent(this, FilesActivity.class)); break;
                case 3: if (web.getUrl() != null) startDownload(web.getUrl(), null, null, null); break;
                case 4: web.zoomIn(); break;
                case 5: web.zoomOut(); break;
                case 6:
                    prefs.setDesktopMode(!prefs.desktopMode());
                    web.getSettings().setUserAgentString(prefs.desktopMode() ? DESKTOP_UA : null);
                    web.reload();
                    break;
                case 7: startActivity(new Intent(this, SettingsActivity.class)); break;
            }
            return true;
        });
        m.show();
    }

    private void updateFav() {
        favBtn.setText(prefs.isFavorite(web.getUrl()) ? "★" : "☆");
    }

    // ---------- cursor para control remoto ----------

    private void setCursor(boolean on, boolean save) {
        cursorOn = on;
        if (save) {
            prefs.setCursor(on);
            Toast.makeText(this, on ? "Cursor activado: usa las flechas y OK para hacer clic" : "Cursor desactivado", Toast.LENGTH_SHORT).show();
        }
        cursorBtn.setAlpha(on ? 1f : 0.5f);
        cursor.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) root.post(() -> {
            if (cx < 0) {
                cx = root.getWidth() / 2f;
                cy = root.getHeight() / 2f;
            }
            placeCursor();
        });
    }

    private void placeCursor() {
        cursor.setTranslationX(cx);
        cursor.setTranslationY(cy);
    }

    private void moveCursor(int dx, int dy, int repeat) {
        float d = getResources().getDisplayMetrics().density;
        float step = d * Math.min(8 + repeat * 3, 40);
        View frame = findViewById(R.id.webFrame);
        float webTop = frame.getTop();
        float nx = cx + dx * step, ny = cy + dy * step;
        float maxX = root.getWidth() - 4 * d, maxY = root.getHeight() - 4 * d;

        // En los bordes de la página, desplazamos el contenido en vez de mover el cursor.
        int scroll = (int) (step * 2.5f);
        if (dy > 0 && ny > maxY - 24 * d && web.canScrollVertically(1)) { web.scrollBy(0, scroll); ny = cy; }
        else if (dy < 0 && cy >= webTop && ny < webTop + 24 * d && web.canScrollVertically(-1)) { web.scrollBy(0, -scroll); ny = cy; }
        if (dx > 0 && nx > maxX - 24 * d && web.canScrollHorizontally(1)) { web.scrollBy(scroll, 0); nx = cx; }
        else if (dx < 0 && nx < 24 * d && web.canScrollHorizontally(-1)) { web.scrollBy(-scroll, 0); nx = cx; }

        cx = Math.max(0, Math.min(maxX, nx));
        cy = Math.max(0, Math.min(maxY, ny));
        placeCursor();
        sendHover();
    }

    private void sendHover() {
        long t = SystemClock.uptimeMillis();
        MotionEvent e = MotionEvent.obtain(t, t, MotionEvent.ACTION_HOVER_MOVE, cx, cy, 0);
        e.setSource(InputDevice.SOURCE_MOUSE);
        root.dispatchGenericMotionEvent(e);
        e.recycle();
    }

    private void touch(int action) {
        long t = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) touchDownTime = t;
        MotionEvent e = MotionEvent.obtain(touchDownTime, t, action, cx + 2, cy + 2, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        root.dispatchTouchEvent(e);
        e.recycle();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;

        // Teclas útiles en controles remotos (Fire TV: ⏪ ⏩ y ≡).
        if (down && customView == null) {
            switch (code) {
                case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                case KeyEvent.KEYCODE_PAGE_DOWN:
                case KeyEvent.KEYCODE_CHANNEL_DOWN:
                    web.pageDown(false);
                    return true;
                case KeyEvent.KEYCODE_MEDIA_REWIND:
                case KeyEvent.KEYCODE_PAGE_UP:
                case KeyEvent.KEYCODE_CHANNEL_UP:
                    web.pageUp(false);
                    return true;
                case KeyEvent.KEYCODE_MENU:
                    if (e.getRepeatCount() == 0) showMenu(findViewById(R.id.bMenu));
                    return true;
            }
        }

        View focus = getCurrentFocus();
        if (focus == address && down && code == KeyEvent.KEYCODE_DPAD_DOWN) {
            hideKeyboard();
            web.requestFocus();
            return true;
        }

        if (cursorOn && customView == null && !(focus instanceof EditText)) {
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (down) moveCursor(-1, 0, e.getRepeatCount());
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (down) moveCursor(1, 0, e.getRepeatCount());
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (down) moveCursor(0, -1, e.getRepeatCount());
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (down) moveCursor(0, 1, e.getRepeatCount());
                    return true;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                case KeyEvent.KEYCODE_BUTTON_A:
                    if (down && e.getRepeatCount() == 0) touch(MotionEvent.ACTION_DOWN);
                    else if (!down) touch(MotionEvent.ACTION_UP);
                    return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void onBackPressed() {
        if (customView != null) {
            hideCustomView();
        } else if (web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(address.getWindowToken(), 0);
    }

    private void hideCustomView() {
        if (customView == null) return;
        fullscreen.removeView(customView);
        fullscreen.setVisibility(View.GONE);
        customView = null;
        if (customCallback != null) customCallback.onCustomViewHidden();
        customCallback = null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        if (cursorOn) cursor.setVisibility(View.VISIBLE);
    }

    // ---------- clientes del WebView ----------

    private class Client extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
            return handle(req.getUrl().toString());
        }

        @Override
        @SuppressWarnings("deprecation")
        public boolean shouldOverrideUrlLoading(WebView view, String url) {
            return handle(url);
        }

        private boolean handle(String url) {
            if (CodeResolver.codeOf(url) != null) {
                CodeResolver.handle(BrowserActivity.this, url);
                return true;
            }
            if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("about:")
                    || url.startsWith("javascript:")) {
                if (Util.looksLikeFile(url) && Util.extensionOf(Uri.parse(url).getLastPathSegment()).equals("apk")) {
                    startDownload(url, null, null, null);
                    return true;
                }
                return false;
            }
            try {
                Intent i = url.startsWith("intent:") ? Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
                        : new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                i.addCategory(Intent.CATEGORY_BROWSABLE);
                i.setComponent(null);
                if (Build.VERSION.SDK_INT >= 15) i.setSelector(null);
                try {
                    startActivity(i);
                } catch (Exception notFound) {
                    String fallback = i.getStringExtra("browser_fallback_url");
                    if (fallback != null) web.loadUrl(fallback);
                    else Toast.makeText(BrowserActivity.this, "No hay app para abrir este enlace", Toast.LENGTH_SHORT).show();
                }
            } catch (Exception ignored) { }
            return true;
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            if (!address.hasFocus()) address.setText(url);
            progress.setVisibility(View.VISIBLE);
            updateFav();
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            if (!address.hasFocus()) address.setText(url);
            progress.setVisibility(View.GONE);
            prefs.addRecent(url);
            updateFav();
        }
    }

    private class Chrome extends WebChromeClient {
        @Override
        public void onProgressChanged(WebView view, int p) {
            progress.setProgress(p);
            progress.setVisibility(p < 100 ? View.VISIBLE : View.GONE);
        }

        @Override
        public void onShowCustomView(View view, CustomViewCallback cb) {
            if (customView != null) { cb.onCustomViewHidden(); return; }
            customView = view;
            customCallback = cb;
            fullscreen.addView(view, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            fullscreen.setVisibility(View.VISIBLE);
            cursor.setVisibility(View.GONE);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }

        @Override
        public void onHideCustomView() {
            hideCustomView();
        }
    }
}
