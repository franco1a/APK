package com.franco.tvloader;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.net.Uri;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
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
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Navegador integrado, pensado para el control remoto (cursor) y también para táctil. */
final class BrowserPanel extends Panel {
    static final String DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36";

    final WebView web;
    private final EditText address;
    private final ProgressBar progress;
    private final ImageButton favBtn, cursorBtn;
    private final ImageView cursor, addrIcon;
    private final FrameLayout broot, fullscreen;
    private final LinearLayout toolbar;
    private final TextView hint;
    private final Runnable hideHint;

    private View customView;
    private WebChromeClient.CustomViewCallback customCallback;
    private boolean loaded, cursorOn, freshSession;
    private float cx = -1, cy = -1;
    private long touchDownTime;
    private View hovered;

    @SuppressLint("SetJavaScriptEnabled")
    BrowserPanel(MainActivity a) {
        super(a, R.layout.panel_browser);
        broot = (FrameLayout) root;
        web = root.findViewById(R.id.web);
        address = root.findViewById(R.id.address);
        progress = root.findViewById(R.id.pageProgress);
        favBtn = root.findViewById(R.id.bFav);
        cursorBtn = root.findViewById(R.id.bCursor);
        cursor = root.findViewById(R.id.cursor);
        addrIcon = root.findViewById(R.id.addrIcon);
        fullscreen = root.findViewById(R.id.fullscreen);
        toolbar = root.findViewById(R.id.toolbar);
        hint = root.findViewById(R.id.hint);
        hideHint = () -> hint.animate().alpha(0f).setDuration(220).withEndAction(() -> hint.setVisibility(View.GONE)).start();

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(a.prefs.javascript());
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportMultipleWindows(false); // las ventanas nuevas se abren aquí mismo
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        if (a.prefs.desktopMode()) s.setUserAgentString(DESKTOP_UA);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setBackgroundColor(0xFF0B0F14);

        web.setWebViewClient(new Client());
        web.setWebChromeClient(new Chrome());
        web.setDownloadListener((url, ua, cd, mime, len) -> download(url, ua, cd, mime));

        bind(R.id.bHome, v -> a.showHome());
        bind(R.id.bBack, v -> { if (web.canGoBack()) web.goBack(); else a.showHome(); });
        bind(R.id.bFwd, v -> { if (web.canGoForward()) web.goForward(); });
        bind(R.id.bReload, v -> web.reload());
        bind(R.id.bFav, v -> toggleFav());
        bind(R.id.bDownload, v -> { if (web.getUrl() != null) download(web.getUrl(), null, null, null); });
        bind(R.id.bCursor, v -> setCursor(!cursorOn, true));
        bind(R.id.bMenu, v -> showMenu());

        Ui.focus(address, 1.0f, (v, has) -> { if (has) showHint("Pulsa OK para escribir una dirección, búsqueda o código", 2500); });
        address.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_GO || id == EditorInfo.IME_ACTION_DONE
                    || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN)) {
                String typed = address.getText().toString();
                hideKeyboard();
                web.requestFocus();
                a.openSmart(typed);
                return true;
            }
            return false;
        });
        setCursor(a.prefs.cursor(), false);

        if (a.isCompact()) {
            // Celular: barra simple (inicio, atrás, dirección, menú); el resto va al menú ⋮.
            for (int id : new int[]{R.id.bFwd, R.id.bReload, R.id.bFav, R.id.bDownload, R.id.bCursor}) {
                root.findViewById(id).setVisibility(View.GONE);
            }
            toolbar.getLayoutParams().height = Ui.dp(a, 64);
            int p = Ui.dp(a, 8);
            toolbar.setPadding(p, 0, p, 0);
            for (int i = 0; i < toolbar.getChildCount(); i++) {
                View c = toolbar.getChildAt(i);
                if (c instanceof ImageButton) {
                    LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) c.getLayoutParams();
                    lp.width = lp.height = Ui.dp(a, 46);
                    lp.rightMargin = Ui.dp(a, 2);
                    int q = Ui.dp(a, 11);
                    c.setPadding(q, q, q, q);
                }
            }
            View addr = (View) address.getParent();
            LinearLayout.LayoutParams alp = (LinearLayout.LayoutParams) addr.getLayoutParams();
            alp.height = Ui.dp(a, 46);
            alp.leftMargin = Ui.dp(a, 4);
            alp.rightMargin = Ui.dp(a, 6);
            address.setTextSize(15);
        }
    }

    void save(android.os.Bundle out) {
        web.saveState(out);
        out.putBoolean("loaded", loaded);
    }

    void restore(android.os.Bundle in) {
        if (in.getBoolean("loaded") && web.restoreState(in) != null) loaded = true;
    }

    private void bind(int id, View.OnClickListener l) {
        View b = root.findViewById(id);
        b.setOnClickListener(l);
        Ui.focus(b, 1.12f, (v, has) -> { if (has && v.getContentDescription() != null) showHint(v.getContentDescription().toString(), 1600); });
    }

    // ---------- navegación ----------

    void load(String url) {
        load(url, false);
    }

    /** fresh = viene del inicio (código o dirección): Atrás desde esa página vuelve al inicio de la app. */
    void load(String url, boolean fresh) {
        loaded = true;
        freshSession = fresh;
        web.loadUrl(url);
        if (cursorOn) web.requestFocus();
    }

    void applySettings() {
        web.getSettings().setJavaScriptEnabled(a.prefs.javascript());
        web.getSettings().setUserAgentString(a.prefs.desktopMode() ? DESKTOP_UA : null);
        setCursor(a.prefs.cursor(), false);
    }

    @Override
    boolean fullscreen() { return true; }

    @Override
    void onShow() {
        web.onResume();
        if (!loaded) load(a.prefs.homePage());
        if (cursorOn) {
            placeCursorLater();
            showHint("Flechas: mover el cursor  ·  OK: clic  ·  ⏪ ⏩: desplazar  ·  Atrás: volver", 4500);
        }
    }

    @Override
    void onHide() {
        web.onPause();
        hint.setVisibility(View.GONE);
    }

    @Override
    boolean onBack() {
        if (customView != null) { hideCustomView(); return true; }
        if (address.hasFocus()) { hideKeyboard(); web.requestFocus(); return true; }
        if (web.canGoBack()) { web.goBack(); return true; }
        return false;
    }

    @Override
    View defaultFocus() {
        return cursorOn ? web : root.findViewById(R.id.bBack);
    }

    void destroy() {
        web.stopLoading();
        web.destroy();
    }

    private void download(String url, String ua, String cd, String mime) {
        if (url.startsWith("blob:") || url.startsWith("data:")) {
            a.toast("Esta página genera el archivo internamente y no se puede descargar así");
            return;
        }
        a.downloads.start(url,
                ua != null ? ua : web.getSettings().getUserAgentString(),
                CookieManager.getInstance().getCookie(url),
                web.getUrl(),
                URLUtil.guessFileName(url, cd, mime));
    }

    private void toggleFav() {
        String u = web.getUrl();
        if (u == null) return;
        a.prefs.toggleFavorite(u);
        updateFav();
        a.toast(a.prefs.isFavorite(u) ? "Añadido a favoritos" : "Quitado de favoritos");
    }

    private void updateFav() {
        boolean fav = a.prefs.isFavorite(web.getUrl());
        favBtn.setImageResource(fav ? R.drawable.ic_star : R.drawable.ic_star_border);
        favBtn.setActivated(fav);
    }

    private void showMenu() {
        boolean desktop = a.prefs.desktopMode();
        a.sheet.open(R.drawable.ic_globe, Ui.ACCENT, "Opciones del navegador", web.getUrl())
                .buttons(true,
                        a.isCompact() ? new Sheet.Btn("Adelante", R.drawable.ic_arrow_forward, Sheet.NORMAL,
                                () -> { if (web.canGoForward()) web.goForward(); }) : null,
                        a.isCompact() ? new Sheet.Btn("Recargar", R.drawable.ic_refresh, Sheet.NORMAL, web::reload) : null,
                        new Sheet.Btn("Descargar esta dirección", R.drawable.ic_download, Sheet.NORMAL,
                                () -> { if (web.getUrl() != null) download(web.getUrl(), null, null, null); }),
                        new Sheet.Btn(a.prefs.isFavorite(web.getUrl()) ? "Quitar de favoritos" : "Añadir a favoritos",
                                R.drawable.ic_star, Sheet.NORMAL, this::toggleFav),
                        new Sheet.Btn("Acercar", R.drawable.ic_zoom_in, Sheet.NORMAL, web::zoomIn).keepOpen(),
                        new Sheet.Btn("Alejar", R.drawable.ic_zoom_out, Sheet.NORMAL, web::zoomOut).keepOpen(),
                        new Sheet.Btn(desktop ? "Ver versión móvil" : "Ver versión de escritorio", R.drawable.ic_desktop,
                                Sheet.NORMAL, () -> {
                                    a.prefs.setDesktopMode(!desktop);
                                    web.getSettings().setUserAgentString(!desktop ? DESKTOP_UA : null);
                                    web.reload();
                                }),
                        new Sheet.Btn(cursorOn ? "Desactivar cursor" : "Activar cursor", R.drawable.ic_mouse,
                                Sheet.NORMAL, () -> setCursor(!cursorOn, true)),
                        new Sheet.Btn("Cerrar", R.drawable.ic_close, Sheet.NORMAL, null));
    }

    private void showHint(String text, long ms) {
        hint.removeCallbacks(hideHint);
        hint.setText(text);
        if (hint.getVisibility() != View.VISIBLE) {
            hint.setAlpha(0f);
            hint.setVisibility(View.VISIBLE);
        }
        hint.animate().alpha(1f).setDuration(180).start();
        hint.postDelayed(hideHint, ms);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) a.getSystemService(MainActivity.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(address.getWindowToken(), 0);
    }

    // ---------- cursor para control remoto ----------

    private void setCursor(boolean on, boolean save) {
        cursorOn = on;
        if (save) {
            a.prefs.setCursor(on);
            a.toast(on ? "Cursor activado: mueve con las flechas y pulsa OK" : "Cursor desactivado: navega con las flechas");
        }
        cursorBtn.setActivated(on);
        cursor.setVisibility(on && customView == null ? View.VISIBLE : View.GONE);
        if (on) {
            placeCursorLater();
            web.requestFocus();
        }
    }

    private void placeCursorLater() {
        broot.post(() -> {
            if (broot.getWidth() == 0) return;
            if (cx <= 0 || cx > broot.getWidth() || cy <= 0 || cy > broot.getHeight()) {
                cx = broot.getWidth() / 2f;
                cy = broot.getHeight() / 2f;
            }
            placeCursor();
        });
    }

    private void placeCursor() {
        cursor.setTranslationX(cx);
        cursor.setTranslationY(cy);
    }

    private void moveCursor(int dx, int dy, int repeat) {
        float d = a.getResources().getDisplayMetrics().density;
        float step = d * Math.min(13 + repeat * 3.5f, 46);
        View frame = root.findViewById(R.id.webFrame);
        float webTop = frame.getTop();
        float nx = cx + dx * step, ny = cy + dy * step;
        float maxX = broot.getWidth() - 6 * d, maxY = broot.getHeight() - 6 * d;
        int scroll = (int) (step * 2.6f);
        float edge = 28 * d;

        // En los bordes, se desplaza la página en vez del cursor.
        if (dy > 0 && ny > maxY - edge && web.canScrollVertically(1)) { web.scrollBy(0, scroll); ny = cy; }
        else if (dy < 0 && cy >= webTop && ny < webTop + edge && web.canScrollVertically(-1)) { web.scrollBy(0, -scroll); ny = cy; }
        if (dx > 0 && nx > maxX - edge && web.canScrollHorizontally(1)) { web.scrollBy(scroll, 0); nx = cx; }
        else if (dx < 0 && nx < edge && web.canScrollHorizontally(-1)) { web.scrollBy(-scroll, 0); nx = cx; }

        cx = Math.max(0, Math.min(maxX, nx));
        cy = Math.max(0, Math.min(maxY, ny));
        placeCursor();
        hoverToolbar();
        long t = SystemClock.uptimeMillis();
        MotionEvent e = MotionEvent.obtain(t, t, MotionEvent.ACTION_HOVER_MOVE, cx, cy, 0);
        e.setSource(InputDevice.SOURCE_MOUSE);
        broot.dispatchGenericMotionEvent(e);
        e.recycle();
    }

    /** Si el cursor pasa sobre un botón de la barra, lo resalta y muestra qué hace. */
    private void hoverToolbar() {
        View found = null;
        if (cy < toolbar.getBottom()) {
            Rect r = new Rect();
            for (int i = 0; i < toolbar.getChildCount(); i++) {
                View c = toolbar.getChildAt(i);
                c.getHitRect(r);
                if (c instanceof ImageButton && r.contains((int) cx, (int) cy)) { found = c; break; }
            }
        }
        if (found == hovered) return;
        if (hovered != null) hovered.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
        hovered = found;
        if (found != null) {
            found.animate().scaleX(1.12f).scaleY(1.12f).setDuration(120).start();
            if (found.getContentDescription() != null) showHint(found.getContentDescription().toString(), 1400);
        }
    }

    private void touch(int action) {
        long t = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) touchDownTime = t;
        float d = a.getResources().getDisplayMetrics().density;
        MotionEvent e = MotionEvent.obtain(touchDownTime, t, action, cx + 3 * d, cy + 2 * d, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        broot.dispatchTouchEvent(e);
        e.recycle();
        if (action == MotionEvent.ACTION_DOWN) {
            cursor.animate().scaleX(0.8f).scaleY(0.8f).setDuration(80).start();
        } else {
            cursor.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
        }
    }

    @Override
    boolean onKey(KeyEvent e) {
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (customView != null) return false;

        if (down) {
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
                    if (e.getRepeatCount() == 0) showMenu();
                    return true;
            }
        }

        View focus = a.getCurrentFocus();
        if (focus == address && down && code == KeyEvent.KEYCODE_DPAD_DOWN) {
            hideKeyboard();
            web.requestFocus();
            return true;
        }

        if (cursorOn && !(focus instanceof EditText)) {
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
        return false;
    }

    private void hideCustomView() {
        if (customView == null) return;
        fullscreen.removeView(customView);
        fullscreen.setVisibility(View.GONE);
        customView = null;
        if (customCallback != null) customCallback.onCustomViewHidden();
        customCallback = null;
        a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        if (cursorOn) cursor.setVisibility(View.VISIBLE);
    }

    private void setAddress(String url) {
        if (address.hasFocus()) return;
        address.setText(url);
        addrIcon.setImageResource(url != null && url.startsWith("https://") ? R.drawable.ic_lock : R.drawable.ic_globe);
    }

    private final java.util.Set<String> retriedHosts = new java.util.HashSet<>();

    /** Carga una petición del navegador por la conexión propia (DNS seguro) cuando el DNS normal la bloquea. */
    private android.webkit.WebResourceResponse proxied(WebResourceRequest req) {
        okhttp3.Response resp = null;
        try {
            String url = req.getUrl().toString();
            okhttp3.Request.Builder rb = new okhttp3.Request.Builder().url(url);
            java.util.Map<String, String> h = req.getRequestHeaders();
            if (h != null) for (java.util.Map.Entry<String, String> e : h.entrySet()) {
                if (e.getKey() == null || e.getValue() == null) continue;
                String k = e.getKey().toLowerCase(java.util.Locale.ROOT);
                if (k.equals("accept-encoding")) continue; // okhttp descomprime por su cuenta
                rb.header(e.getKey(), e.getValue());
            }
            String ua = web.getSettings().getUserAgentString();
            if (ua != null) rb.header("User-Agent", ua);
            String cookie = CookieManager.getInstance().getCookie(url);
            if (cookie != null) rb.header("Cookie", cookie);
            resp = HttpCore.client().newCall(rb.build()).execute();
            for (String sc : resp.headers("Set-Cookie")) CookieManager.getInstance().setCookie(url, sc);
            int code = resp.code();
            if (code >= 300 && code < 400) { resp.close(); return null; }
            okhttp3.ResponseBody body = resp.body();
            okhttp3.MediaType type = body == null ? null : body.contentType();
            String mime = type == null ? "application/octet-stream" : type.type() + "/" + type.subtype();
            String charset = type != null && type.charset() != null ? type.charset().name() : null;
            java.util.Map<String, String> headers = new java.util.HashMap<>();
            for (String name : resp.headers().names()) {
                String n = name.toLowerCase(java.util.Locale.ROOT);
                if (n.equals("content-encoding") || n.equals("content-length") || n.equals("set-cookie")
                        || n.equals("transfer-encoding")) continue;
                headers.put(name, resp.header(name));
            }
            String reason = resp.message() == null || resp.message().isEmpty() ? "OK" : resp.message();
            return new android.webkit.WebResourceResponse(mime, charset, code, reason, headers,
                    body == null ? new java.io.ByteArrayInputStream(new byte[0]) : body.byteStream());
        } catch (Exception e) {
            if (resp != null) resp.close();
            return null; // que lo intente el navegador normal
        }
    }

    private class Client extends WebViewClient {
        @Override
        public android.webkit.WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
            Uri u = req.getUrl();
            String scheme = u.getScheme();
            if (!"GET".equalsIgnoreCase(req.getMethod()) || scheme == null || !scheme.startsWith("http")) return null;
            if (!HttpCore.needsSecureDns(u.getHost())) return null;
            return proxied(req);
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest req, android.webkit.WebResourceError err) {
            if (android.os.Build.VERSION.SDK_INT < 23 || !req.isForMainFrame()) return;
            if (err.getErrorCode() == ERROR_HOST_LOOKUP) retryWithSecureDns(req.getUrl().getHost());
        }

        @Override
        @SuppressWarnings("deprecation")
        public void onReceivedError(WebView view, int code, String description, String failingUrl) {
            if (code == ERROR_HOST_LOOKUP && failingUrl != null) retryWithSecureDns(Uri.parse(failingUrl).getHost());
        }

        private void retryWithSecureDns(String host) {
            if (host == null || !retriedHosts.add(host)) return;
            new Thread(() -> {
                if (HttpCore.needsSecureDns(host)) {
                    web.post(() -> {
                        a.toast("Tu proveedor bloquea " + host + ". Abriéndolo con DNS seguro…");
                        web.reload();
                    });
                }
            }, "dns").start();
        }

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
                CodeResolver.handle(a, url);
                return true;
            }
            if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("about:")
                    || url.startsWith("javascript:")) {
                if ("apk".equals(Util.extensionOf(Uri.parse(url).getLastPathSegment()))) {
                    download(url, null, null, null);
                    return true;
                }
                return false; // se queda dentro del navegador de la app
            }
            try {
                Intent i = url.startsWith("intent:") ? Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
                        : new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                String fallback = i.getStringExtra("browser_fallback_url");
                if (fallback != null) {
                    web.loadUrl(fallback); // preferimos quedarnos en la app
                    return true;
                }
                i.addCategory(Intent.CATEGORY_BROWSABLE);
                i.setComponent(null);
                i.setSelector(null);
                a.startActivity(i);
            } catch (Exception e) {
                a.toast("No hay ninguna app para abrir este enlace");
            }
            return true;
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            setAddress(url);
            progress.setVisibility(View.VISIBLE);
            updateFav();
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            setAddress(url);
            progress.setVisibility(View.INVISIBLE);
            if (freshSession) {
                freshSession = false;
                web.clearHistory();
            }
            a.prefs.addRecent(url);
            updateFav();
        }
    }

    private class Chrome extends WebChromeClient {
        @Override
        public void onProgressChanged(WebView view, int p) {
            progress.setProgress(p);
            progress.setVisibility(p < 100 ? View.VISIBLE : View.INVISIBLE);
        }

        @Override
        public void onShowCustomView(View view, CustomViewCallback cb) {
            if (customView != null) { cb.onCustomViewHidden(); return; }
            customView = view;
            customCallback = cb;
            fullscreen.addView(view, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            fullscreen.setVisibility(View.VISIBLE);
            cursor.setVisibility(View.GONE);
            a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }

        @Override
        public void onHideCustomView() {
            hideCustomView();
        }
    }
}
