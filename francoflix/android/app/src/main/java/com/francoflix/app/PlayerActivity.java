package com.francoflix.app;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Reproductor nativo de FrancoFlix (ExoPlayer / Media3).
 * Reproduce MP4, MKV, WebM, HLS (m3u8), etc. Controles propios: volver, título, -10 s / play / +10 s,
 * barra con tiempo restante, Velocidad, Bloquear, Episodios, Audio y subtítulos y Siguiente episodio.
 * Funciona con pantalla táctil y con el control remoto de Android TV / Fire TV.
 */
@OptIn(markerClass = UnstableApi.class)
public class PlayerActivity extends AppCompatActivity {
    public static final String EXTRA_ITEMS = "items";
    public static final String EXTRA_INDEX = "index";
    public static final String EXTRA_START = "startMs";
    public static final String EXTRA_SHOW = "show";

    private static final long HIDE_MS = 4500;
    private static final long SEEK_MS = 10_000;
    private static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f};
    private static final String[] SPEED_LABELS = {"0.5x", "0.75x", "1x (normal)", "1.25x", "1.5x"};

    private static class Item {
        String url = "", title = "", subtitle = "", episodeLabel = "";
        int season = 0, episode = 0;
        final List<String[]> subs = new ArrayList<>(); // url, label, lang
    }

    private final List<Item> items = new ArrayList<>();
    private int index = 0;
    private String showTitle = "";
    private boolean isTv;
    private boolean forceHls = false;

    private ExoPlayer player;
    private PlayerView playerView;
    private View controls, panel, errorBox, unlockBar, nextCard;
    private LinearLayout panelContent;
    private ProgressBar buffering;
    private ImageButton playBtn;
    private SeekBar seek;
    private TextView timeText, titleText, subtitleText, speedBtn, lockBtn, episodesBtn, audioBtn, nextBtn, seekHint, errorMsg, nextGo;
    private boolean locked = false, userSeeking = false, nextDismissed = false, finishedSent = false;
    private int speedIdx = 2;
    private long pendingSeekTarget = -1;
    private int countdown = 0;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideRunnable = this::hideControls;
    private final Runnable hintHide = () -> seekHint.setVisibility(View.GONE);
    private final Runnable progressRunnable = new Runnable() {
        @Override public void run() { updateProgress(); handler.postDelayed(this, 500); }
    };
    private final Runnable countdownRunnable = new Runnable() {
        @Override public void run() {
            if (nextCard.getVisibility() != View.VISIBLE) return;
            countdown--;
            if (countdown <= 0) { playIndex(index + 1, 0); return; }
            nextGo.setText("Siguiente episodio en " + countdown);
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.ff_player);
        isTv = getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)
            || (getResources().getConfiguration().uiMode & Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION
            || !getPackageManager().hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN);
        parseIntent(getIntent());
        bindViews();
        hideSystemBars();
        initPlayer();
        long start = getIntent().getLongExtra(EXTRA_START, 0L);
        if (savedInstanceState != null) {
            index = savedInstanceState.getInt("idx", index);
            start = savedInstanceState.getLong("pos", start);
        }
        playIndex(index, start);
    }

    private void parseIntent(Intent intent) {
        showTitle = nz(intent.getStringExtra(EXTRA_SHOW));
        index = intent.getIntExtra(EXTRA_INDEX, 0);
        try {
            JSONArray arr = new JSONArray(nz(intent.getStringExtra(EXTRA_ITEMS)));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Item it = new Item();
                it.url = o.optString("url", "");
                it.title = o.optString("title", "");
                it.subtitle = o.optString("subtitle", "");
                it.episodeLabel = o.optString("episodeLabel", "");
                it.season = o.optInt("season", 0);
                it.episode = o.optInt("episode", 0);
                JSONArray subs = o.optJSONArray("subtitles");
                if (subs != null) for (int j = 0; j < subs.length(); j++) {
                    JSONObject s = subs.optJSONObject(j);
                    if (s == null || s.optString("url", "").isEmpty()) continue;
                    it.subs.add(new String[]{s.optString("url"), s.optString("label", "Subtítulos"), s.optString("lang", "")});
                }
                if (!it.url.isEmpty()) items.add(it);
            }
        } catch (Exception ignored) { }
        if (index < 0 || index >= items.size()) index = 0;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void bindViews() {
        playerView = findViewById(R.id.ff_player_view);
        controls = findViewById(R.id.ff_controls);
        panel = findViewById(R.id.ff_panel);
        panelContent = findViewById(R.id.ff_panel_content);
        errorBox = findViewById(R.id.ff_error);
        unlockBar = findViewById(R.id.ff_unlock);
        nextCard = findViewById(R.id.ff_next_card);
        buffering = findViewById(R.id.ff_buffering);
        playBtn = findViewById(R.id.ff_play);
        seek = findViewById(R.id.ff_seek);
        timeText = findViewById(R.id.ff_time);
        titleText = findViewById(R.id.ff_title);
        subtitleText = findViewById(R.id.ff_subtitle);
        speedBtn = findViewById(R.id.ff_speed);
        lockBtn = findViewById(R.id.ff_lock);
        episodesBtn = findViewById(R.id.ff_episodes);
        audioBtn = findViewById(R.id.ff_audio);
        nextBtn = findViewById(R.id.ff_next);
        seekHint = findViewById(R.id.ff_seek_hint);
        errorMsg = findViewById(R.id.ff_error_msg);
        nextGo = findViewById(R.id.ff_next_go);

        findViewById(R.id.ff_back).setOnClickListener(v -> finishWithResult(false));
        playBtn.setOnClickListener(v -> { togglePlay(); showControls(); });
        findViewById(R.id.ff_rew).setOnClickListener(v -> { seekBy(-SEEK_MS); showControls(); });
        findViewById(R.id.ff_fwd).setOnClickListener(v -> { seekBy(SEEK_MS); showControls(); });
        speedBtn.setOnClickListener(v -> openSpeedPanel());
        lockBtn.setOnClickListener(v -> setLocked(true));
        episodesBtn.setOnClickListener(v -> openEpisodesPanel());
        audioBtn.setOnClickListener(v -> openTracksPanel());
        nextBtn.setOnClickListener(v -> playIndex(index + 1, 0));
        unlockBar.setOnClickListener(v -> setLocked(false));
        findViewById(R.id.ff_panel_close).setOnClickListener(v -> closePanel());
        findViewById(R.id.ff_retry).setOnClickListener(v -> retry());
        findViewById(R.id.ff_exit).setOnClickListener(v -> finishWithResult(false));
        nextGo.setOnClickListener(v -> playIndex(index + 1, 0));
        findViewById(R.id.ff_next_credits).setOnClickListener(v -> { nextDismissed = true; hideNextCard(); });

        // En TV y en táctil: mantener los controles visibles mientras se usan.
        View.OnFocusChangeListener grow = (v, has) -> {
            float s = has ? 1.12f : 1f;
            v.animate().scaleX(s).scaleY(s).setDuration(120).start();
            if (has) showControls();
        };
        for (int id : new int[]{R.id.ff_back, R.id.ff_play, R.id.ff_rew, R.id.ff_fwd}) findViewById(id).setOnFocusChangeListener(grow);
        for (TextView b : new TextView[]{speedBtn, lockBtn, episodesBtn, audioBtn, nextBtn}) {
            b.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
            b.setOnFocusChangeListener((v, has) -> { if (has) showControls(); });
        }

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (fromUser && player != null) {
                    long d = player.getDuration();
                    if (d > 0) timeText.setText(fmt(d - d * p / 1000));
                    showControls();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s) { userSeeking = true; handler.removeCallbacks(hideRunnable); }
            @Override public void onStopTrackingTouch(SeekBar s) {
                userSeeking = false;
                long d = player.getDuration();
                if (d > 0) player.seekTo(d * s.getProgress() / 1000);
                showControls();
            }
        });
        seek.setOnKeyListener((v, keyCode, e) -> {
            if (e.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) { seekBy(-SEEK_MS); showControls(); return true; }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) { seekBy(SEEK_MS); showControls(); return true; }
            return false;
        });
        seek.setOnFocusChangeListener((v, has) -> { if (has) showControls(); });

        // Toques: un toque muestra/oculta los controles; doble toque a los costados salta 10 s.
        GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (locked) { flashUnlockBar(); return true; }
                if (controls.getVisibility() == View.VISIBLE) hideControls(); else showControls();
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (locked) { flashUnlockBar(); return true; }
                float w = playerView.getWidth();
                if (e.getX() < w / 3f) seekBy(-SEEK_MS);
                else if (e.getX() > w * 2f / 3f) seekBy(SEEK_MS);
                else togglePlay();
                return true;
            }
        });
        View touch = findViewById(R.id.ff_root);
        touch.setOnTouchListener((v, e) -> gd.onTouchEvent(e));
        controls.setOnTouchListener((v, e) -> gd.onTouchEvent(e));

        titleText.setTextSize(TypedValue.COMPLEX_UNIT_SP, isTv ? 20 : 17);
        adaptBarButtons();

        // Recorrido del foco con el control remoto: Reproducir → barra → botones de abajo (sin saltar a "Volver").
        playBtn.setNextFocusDownId(R.id.ff_seek);
        findViewById(R.id.ff_rew).setNextFocusDownId(R.id.ff_seek);
        findViewById(R.id.ff_fwd).setNextFocusDownId(R.id.ff_seek);
        seek.setNextFocusUpId(R.id.ff_play);
        seek.setNextFocusDownId(R.id.ff_speed);
        speedBtn.setNextFocusLeftId(R.id.ff_speed);
        for (TextView b : new TextView[]{speedBtn, lockBtn, episodesBtn, audioBtn, nextBtn}) {
            b.setNextFocusUpId(R.id.ff_seek);
            b.setNextFocusDownId(b.getId());
        }
        nextBtn.setNextFocusRightId(R.id.ff_next);
    }

    // En pantallas angostas (celulares) los botones de abajo usan textos más cortos para que entren todos.
    private void adaptBarButtons() {
        float wDp = getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density;
        float hDp = getResources().getDisplayMetrics().heightPixels / getResources().getDisplayMetrics().density;
        float w = Math.max(wDp, hDp); // el reproductor siempre está horizontal
        if (w >= 1100) return;
        boolean tiny = w < 700;
        for (TextView b : new TextView[]{speedBtn, lockBtn, episodesBtn, audioBtn, nextBtn}) {
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, tiny ? 11 : 13);
            b.setPadding(dp(8), 0, dp(8), 0);
            b.setCompoundDrawablePadding(dp(5));
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) b.getLayoutParams();
            lp.setMarginStart(dp(2));
            lp.setMarginEnd(dp(2));
            b.setLayoutParams(lp);
        }
        audioBtn.setText(tiny ? "Audio/Subt." : "Audio y subtítulos");
        nextBtn.setText(tiny ? "Siguiente" : "Sig. episodio");
        if (tiny) { speedBtn.setTag("short"); speedBtn.setText("1x"); }
    }

    private void initPlayer() {
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(30_000)
            .setUserAgent("FrancoFlix/1.0 (Linux; Android) ExoPlayer");
        DefaultDataSource.Factory data = new DefaultDataSource.Factory(this, http);
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(this)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER);
        player = new ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(new DefaultMediaSourceFactory(data))
            .setSeekBackIncrementMs(SEEK_MS)
            .setSeekForwardIncrementMs(SEEK_MS)
            .build();
        // Subtítulos y audio: preferir español.
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
            .setPreferredAudioLanguages("es", "spa")
            .setPreferredTextLanguages("es", "spa")
            .build());
        playerView.setPlayer(player);
        playerView.setKeepContentOnPlayerReset(false);
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                buffering.setVisibility(state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                if (state == Player.STATE_READY) {
                    errorBox.setVisibility(View.GONE);
                    if (pendingSeekTarget >= 0) pendingSeekTarget = -1;
                }
                if (state == Player.STATE_ENDED) onEnded();
                updatePlayIcon();
            }
            @Override public void onIsPlayingChanged(boolean playing) {
                updatePlayIcon();
                if (playing) scheduleHide(); else if (!locked) showControls();
            }
            @Override public void onPlayerError(PlaybackException error) { onError(error); }
            @Override public void onTracksChanged(Tracks tracks) { checkAudioSupport(tracks); }
        });
    }

    // ---------------- reproducción ----------------
    private void playIndex(int i, long startMs) {
        if (i < 0 || i >= items.size()) { finishWithResult(true); return; }
        index = i;
        forceHls = false;
        nextDismissed = false;
        hideNextCard();
        closePanel();
        errorBox.setVisibility(View.GONE);
        Item it = items.get(i);
        titleText.setText(showTitle.isEmpty() ? it.title : showTitle);
        String sub = showTitle.isEmpty() ? it.subtitle : (it.episodeLabel + (it.title.isEmpty() ? "" : "  " + it.title)).trim();
        subtitleText.setText(sub);
        subtitleText.setVisibility(sub.isEmpty() ? View.GONE : View.VISIBLE);
        boolean multi = items.size() > 1;
        episodesBtn.setVisibility(multi ? View.VISIBLE : View.GONE);
        nextBtn.setVisibility(index + 1 < items.size() ? View.VISIBLE : View.GONE);
        audioBtn.setNextFocusRightId(index + 1 < items.size() ? R.id.ff_next : R.id.ff_audio);
        player.setMediaItem(buildMediaItem(it), Math.max(0, startMs));
        player.setPlaybackParameters(new PlaybackParameters(SPEEDS[speedIdx]));
        player.prepare();
        player.play();
        handler.removeCallbacks(progressRunnable);
        handler.post(progressRunnable);
        showControls();
        if (isTv) playBtn.requestFocus();
    }

    private MediaItem buildMediaItem(Item it) {
        MediaItem.Builder b = new MediaItem.Builder()
            .setUri(Uri.parse(it.url))
            .setMediaMetadata(new MediaMetadata.Builder().setTitle(it.title).build());
        String lower = it.url.toLowerCase(Locale.ROOT);
        if (forceHls || lower.contains(".m3u8") || lower.contains("/hls/") || lower.contains("format=m3u8")) b.setMimeType(MimeTypes.APPLICATION_M3U8);
        else if (lower.contains(".mpd")) b.setMimeType(MimeTypes.APPLICATION_MPD);
        if (!it.subs.isEmpty()) {
            List<MediaItem.SubtitleConfiguration> list = new ArrayList<>();
            for (String[] s : it.subs) {
                String u = s[0].toLowerCase(Locale.ROOT);
                String mime = u.contains(".srt") ? MimeTypes.APPLICATION_SUBRIP
                    : (u.contains(".ass") || u.contains(".ssa")) ? MimeTypes.TEXT_SSA
                    : u.contains(".ttml") || u.contains(".xml") ? MimeTypes.APPLICATION_TTML : MimeTypes.TEXT_VTT;
                list.add(new MediaItem.SubtitleConfiguration.Builder(Uri.parse(s[0]))
                    .setMimeType(mime).setLabel(s[1]).setLanguage(s[2].isEmpty() ? null : s[2]).build());
            }
            b.setSubtitleConfigurations(list);
        }
        return b.build();
    }

    private void retry() {
        errorBox.setVisibility(View.GONE);
        long pos = Math.max(0, player.getCurrentPosition());
        player.setMediaItem(buildMediaItem(items.get(index)), pos);
        player.prepare();
        player.play();
    }

    private void onError(PlaybackException e) {
        // Si el formato no se reconoce, probar como transmisión HLS (algunas listas no ponen .m3u8 en la URL).
        if (!forceHls && (e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                || e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED)) {
            forceHls = true;
            player.setMediaItem(buildMediaItem(items.get(index)), Math.max(0, player.getCurrentPosition()));
            player.prepare();
            player.play();
            return;
        }
        String msg;
        switch (e.errorCode) {
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED:
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT:
                msg = "No hay conexión con el servidor del video. Revisá tu internet e intentá de nuevo."; break;
            case PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS:
                msg = "El servidor del video rechazó la conexión o el enlace ya no existe."; break;
            case PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND:
                msg = "El video no existe en esa dirección."; break;
            case PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED:
                msg = "El enlace del video no es seguro y el dispositivo lo bloqueó."; break;
            case PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED:
            case PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED:
            case PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED:
                msg = "El formato del archivo no es compatible o el archivo está dañado."; break;
            case PlaybackException.ERROR_CODE_DECODER_INIT_FAILED:
            case PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED:
            case PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED:
            case PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES:
                msg = "Este dispositivo no puede decodificar el video (códec o resolución no soportados)."; break;
            case PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW:
                player.seekToDefaultPosition(); player.prepare(); return;
            default:
                msg = "Ocurrió un error al reproducir (" + e.getErrorCodeName() + ").";
        }
        buffering.setVisibility(View.GONE);
        errorMsg.setText(msg);
        errorBox.setVisibility(View.VISIBLE);
        hideControls();
        findViewById(R.id.ff_retry).requestFocus();
    }

    private boolean audioWarned = false;
    private void checkAudioSupport(Tracks tracks) {
        boolean hasAudio = false, supported = false;
        for (Tracks.Group g : tracks.getGroups()) {
            if (g.getType() != C.TRACK_TYPE_AUDIO) continue;
            hasAudio = true;
            for (int i = 0; i < g.length; i++) if (g.isTrackSupported(i)) supported = true;
        }
        if (hasAudio && !supported && !audioWarned) {
            audioWarned = true;
            Toast.makeText(this, "El audio de este video (por ejemplo AC3/DTS) no es compatible con este dispositivo.", Toast.LENGTH_LONG).show();
        }
    }

    private void onEnded() {
        if (index + 1 < items.size()) { playIndex(index + 1, 0); return; }
        finishWithResult(true);
    }

    private void togglePlay() {
        if (player.getPlaybackState() == Player.STATE_ENDED) { player.seekTo(0); player.play(); return; }
        if (player.isPlaying()) player.pause(); else player.play();
    }

    private void seekBy(long delta) {
        long d = player.getDuration();
        long base = pendingSeekTarget >= 0 ? pendingSeekTarget : player.getCurrentPosition();
        long target = Math.max(0, base + delta);
        if (d > 0) target = Math.min(target, d - 500);
        pendingSeekTarget = target;
        player.seekTo(target);
        handler.removeCallbacks(clearPending);
        handler.postDelayed(clearPending, 800);
        seekHint.setText(delta < 0 ? "« 10 s" : "10 s »");
        seekHint.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hintHide);
        handler.postDelayed(hintHide, 700);
        updateProgress();
    }
    private final Runnable clearPending = () -> pendingSeekTarget = -1;

    private void updateProgress() {
        if (player == null) return;
        long d = player.getDuration(), p = pendingSeekTarget >= 0 ? pendingSeekTarget : player.getCurrentPosition();
        if (d > 0 && d != C.TIME_UNSET) {
            if (!userSeeking) {
                seek.setProgress((int) (p * 1000 / d));
                seek.setSecondaryProgress((int) (player.getBufferedPosition() * 1000 / d));
                timeText.setText(fmt(Math.max(0, d - p)));
            }
            seek.setEnabled(true);
            // Tarjeta "Siguiente episodio" en los últimos 25 segundos (como en las plataformas de streaming).
            if (index + 1 < items.size() && !nextDismissed && d - p < 25_000 && d > 120_000 && player.isPlaying()
                    && nextCard.getVisibility() != View.VISIBLE && !locked) showNextCard();
        } else {
            seek.setEnabled(false);
            timeText.setText(fmt(p));
        }
    }

    private void showNextCard() {
        nextCard.setVisibility(View.VISIBLE);
        countdown = 10;
        nextGo.setText("Siguiente episodio en " + countdown);
        handler.removeCallbacks(countdownRunnable);
        handler.postDelayed(countdownRunnable, 1000);
        if (controls.getVisibility() != View.VISIBLE || isTv) nextGo.requestFocus();
    }
    private void hideNextCard() {
        handler.removeCallbacks(countdownRunnable);
        nextCard.setVisibility(View.GONE);
    }

    private void updatePlayIcon() {
        boolean playing = player != null && player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_ENDED;
        playBtn.setImageResource(playing ? R.drawable.ff_ic_pause : R.drawable.ff_ic_play);
    }

    // ---------------- controles ----------------
    private void showControls() {
        if (locked) { flashUnlockBar(); return; }
        if (panel.getVisibility() == View.VISIBLE || errorBox.getVisibility() == View.VISIBLE) return;
        if (controls.getVisibility() != View.VISIBLE) {
            controls.setAlpha(0f);
            controls.setVisibility(View.VISIBLE);
            controls.animate().alpha(1f).setDuration(180).start();
            if (isTv && getCurrentFocus() == null) playBtn.requestFocus();
        }
        updateProgress();
        scheduleHide();
    }
    private void scheduleHide() {
        handler.removeCallbacks(hideRunnable);
        if (player != null && player.isPlaying() && !userSeeking) handler.postDelayed(hideRunnable, HIDE_MS);
    }
    private void hideControls() {
        handler.removeCallbacks(hideRunnable);
        if (controls.getVisibility() != View.VISIBLE) return;
        controls.animate().alpha(0f).setDuration(220).withEndAction(() -> controls.setVisibility(View.GONE)).start();
    }

    private void setLocked(boolean l) {
        locked = l;
        if (l) {
            hideControls();
            flashUnlockBar();
        } else {
            unlockBar.setVisibility(View.GONE);
            showControls();
        }
    }
    private final Runnable unlockHide = () -> { if (locked) unlockBar.setVisibility(View.GONE); };
    private void flashUnlockBar() {
        ((TextView) findViewById(R.id.ff_unlock_hint)).setText(isTv ? "Mantené OK para desbloquear" : "Tocá para desbloquear");
        unlockBar.setVisibility(View.VISIBLE);
        if (isTv) unlockBar.requestFocus();
        handler.removeCallbacks(unlockHide);
        handler.postDelayed(unlockHide, 3000);
    }

    // ---------------- paneles (velocidad, audio/subtítulos, episodios) ----------------
    private void openPanel() {
        hideControls();
        handler.removeCallbacks(hideRunnable);
        panelContent.removeAllViews();
        panel.setVisibility(View.VISIBLE);
    }
    private void closePanel() {
        if (panel.getVisibility() != View.VISIBLE) return;
        panel.setVisibility(View.GONE);
        showControls();
    }

    private LinearLayout column(String heading, float weight) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView h = new TextView(this);
        h.setText(heading);
        h.setTextColor(Color.WHITE);
        h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setPadding(0, 0, 0, dp(12));
        col.addView(h);
        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        col.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        col.setTag(list);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight);
        lp.setMarginEnd(dp(24));
        panelContent.addView(col, lp);
        return list;
    }

    private TextView option(LinearLayout list, String text, boolean selected, View.OnClickListener click) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        t.setTextColor(selected ? Color.WHITE : 0xB3FFFFFF);
        t.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(8), dp(10), dp(12), dp(10));
        t.setCompoundDrawablePadding(dp(10));
        t.setCompoundDrawablesRelativeWithIntrinsicBounds(selected ? R.drawable.ff_ic_check : R.drawable.ff_ic_blank, 0, 0, 0);
        t.setBackgroundResource(R.drawable.ff_item_bg);
        t.setFocusable(true);
        t.setClickable(true);
        t.setOnClickListener(click);
        list.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return t;
    }

    private void openSpeedPanel() {
        openPanel();
        LinearLayout list = column("Velocidad de reproducción", 1f);
        TextView focus = null;
        for (int i = 0; i < SPEEDS.length; i++) {
            final int k = i;
            TextView t = option(list, SPEED_LABELS[i], i == speedIdx, v -> {
                speedIdx = k;
                player.setPlaybackParameters(new PlaybackParameters(SPEEDS[k]));
                String sp = k == 2 ? "1x" : SPEED_LABELS[k];
                speedBtn.setText("short".equals(speedBtn.getTag()) ? sp : "Velocidad (" + sp + ")");
                closePanel();
            });
            if (i == speedIdx) focus = t;
        }
        if (focus != null) focus.requestFocus();
    }

    private static class TrackRef { Tracks.Group group; int index; }

    private void openTracksPanel() {
        openPanel();
        LinearLayout audio = column("Audio", 1f);
        LinearLayout text = column("Subtítulos", 1f);
        List<TrackRef> audios = new ArrayList<>(), texts = new ArrayList<>();
        for (Tracks.Group g : player.getCurrentTracks().getGroups()) {
            for (int i = 0; i < g.length; i++) {
                if (!g.isTrackSupported(i)) continue;
                TrackRef r = new TrackRef(); r.group = g; r.index = i;
                if (g.getType() == C.TRACK_TYPE_AUDIO) audios.add(r);
                else if (g.getType() == C.TRACK_TYPE_TEXT) texts.add(r);
            }
        }
        TextView first = null;
        if (audios.isEmpty()) option(audio, "Original", true, v -> closePanel());
        int n = 1;
        for (TrackRef r : audios) {
            Format f = r.group.getTrackFormat(r.index);
            String label = trackLabel(f, "Audio " + n++);
            if (f.channelCount >= 6) label += " (5.1)";
            TextView t = option(audio, label, r.group.isTrackSelected(r.index), v -> {
                player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                    .setOverrideForType(new TrackSelectionOverride(r.group.getMediaTrackGroup(), r.index)).build());
                closePanel();
            });
            if (first == null || r.group.isTrackSelected(r.index)) first = t;
        }
        TrackSelectionParameters params = player.getTrackSelectionParameters();
        boolean textOff = params.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT);
        boolean anySelected = false;
        for (TrackRef r : texts) if (r.group.isTrackSelected(r.index)) anySelected = true;
        option(text, "Desactivados", textOff || !anySelected, v -> {
            player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build());
            closePanel();
        });
        n = 1;
        for (TrackRef r : texts) {
            Format f = r.group.getTrackFormat(r.index);
            option(text, trackLabel(f, "Subtítulos " + n++), !textOff && r.group.isTrackSelected(r.index), v -> {
                player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(new TrackSelectionOverride(r.group.getMediaTrackGroup(), r.index)).build());
                closePanel();
            });
        }
        if (texts.isEmpty()) {
            TextView none = new TextView(this);
            none.setText("Este video no tiene subtítulos.");
            none.setTextColor(0x80FFFFFF);
            none.setPadding(dp(8), dp(10), 0, 0);
            text.addView(none);
        }
        if (first != null) first.requestFocus();
    }

    private String trackLabel(Format f, String fallback) {
        String label = f.label;
        if (TextUtils.isEmpty(label) && !TextUtils.isEmpty(f.language) && !"und".equals(f.language)) {
            Locale l = Locale.forLanguageTag(f.language);
            label = l.getDisplayLanguage(new Locale("es"));
            if (!label.isEmpty()) label = label.substring(0, 1).toUpperCase(Locale.ROOT) + label.substring(1);
        }
        return TextUtils.isEmpty(label) ? fallback : label;
    }

    private void openEpisodesPanel() {
        openPanel();
        TreeMap<Integer, List<Integer>> bySeason = new TreeMap<>();
        for (int i = 0; i < items.size(); i++) {
            int s = items.get(i).season;
            if (!bySeason.containsKey(s)) bySeason.put(s, new ArrayList<>());
            bySeason.get(s).add(i);
        }
        int curSeason = items.get(index).season;
        if (bySeason.size() > 1) {
            LinearLayout seasons = column("Temporadas", 0.45f);
            for (Integer s : bySeason.keySet()) {
                option(seasons, s > 0 ? "Temporada " + s : "Episodios", s == curSeason, v -> showSeasonEpisodes(bySeason, s));
            }
        }
        showSeasonEpisodes(bySeason, curSeason);
    }

    private void showSeasonEpisodes(TreeMap<Integer, List<Integer>> bySeason, int season) {
        // La columna de episodios es siempre la última.
        if (bySeason.size() > 1 && panelContent.getChildCount() > 1) panelContent.removeViewAt(panelContent.getChildCount() - 1);
        else if (bySeason.size() <= 1) panelContent.removeAllViews();
        LinearLayout list = column(season > 0 ? (showTitle.isEmpty() ? "" : showTitle + " · ") + "Temporada " + season : "Episodios", 1.4f);
        TextView focus = null;
        List<Integer> eps = bySeason.get(season);
        if (eps == null) return;
        for (int i : eps) {
            Item it = items.get(i);
            String label = (it.episode > 0 ? it.episode + ". " : "") + (it.title.isEmpty() ? "Episodio" : it.title);
            TextView t = option(list, label, i == index, v -> playIndex(i, 0));
            if (i == index || focus == null) focus = t;
        }
        if (focus != null) focus.requestFocus();
    }

    // ---------------- teclas (control remoto) ----------------
    private long okDownAt = 0;

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        boolean back = k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_ESCAPE;

        // Teclas multimedia: siempre.
        if (down) switch (k) {
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: case KeyEvent.KEYCODE_HEADSETHOOK: case KeyEvent.KEYCODE_SPACE:
                if (!locked) { togglePlay(); showControls(); } return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY: player.play(); return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE: player.pause(); showControls(); return true;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: if (!locked) seekBy(SEEK_MS); return true;
            case KeyEvent.KEYCODE_MEDIA_REWIND: if (!locked) seekBy(-SEEK_MS); return true;
            case KeyEvent.KEYCODE_MEDIA_NEXT: if (!locked && index + 1 < items.size()) playIndex(index + 1, 0); return true;
            case KeyEvent.KEYCODE_MEDIA_STOP: finishWithResult(false); return true;
            default: break;
        }

        if (locked) {
            boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER;
            if (ok && down && e.getRepeatCount() == 0) okDownAt = e.getEventTime();
            if (ok && down && e.getEventTime() - okDownAt > 900) { setLocked(false); return true; }
            if (down) flashUnlockBar();
            return true;
        }

        if (panel.getVisibility() == View.VISIBLE) {
            if (back) { if (!down) closePanel(); return true; }
            return super.dispatchKeyEvent(e);
        }
        if (errorBox.getVisibility() == View.VISIBLE) {
            if (back) { if (!down) finishWithResult(false); return true; }
            return super.dispatchKeyEvent(e);
        }
        if (back) {
            if (!down) {
                if (controls.getVisibility() == View.VISIBLE && isTv) hideControls();
                else finishWithResult(false);
            }
            return true;
        }

        if (nextCard.getVisibility() == View.VISIBLE && controls.getVisibility() != View.VISIBLE) return super.dispatchKeyEvent(e);

        // Controles ocultos: izquierda/derecha saltan 10 s, OK pausa, arriba/abajo muestran los controles.
        if (controls.getVisibility() != View.VISIBLE) {
            if (!down) return true;
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT: seekBy(-SEEK_MS); showControls(); seek.requestFocus(); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: seekBy(SEEK_MS); showControls(); seek.requestFocus(); return true;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
                    togglePlay(); showControls(); playBtn.requestFocus(); return true;
                case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
                    showControls(); playBtn.requestFocus(); return true;
                default: return super.dispatchKeyEvent(e);
            }
        }
        if (down) scheduleHide();
        return super.dispatchKeyEvent(e);
    }

    // ---------------- ciclo de vida ----------------
    private void finishWithResult(boolean ended) {
        if (!finishedSent) {
            finishedSent = true;
            Intent data = new Intent();
            data.putExtra("index", index);
            data.putExtra("positionMs", player != null ? Math.max(0, player.getCurrentPosition()) : 0L);
            long d = player != null ? player.getDuration() : 0;
            data.putExtra("durationMs", d > 0 ? d : 0L);
            data.putExtra("ended", ended);
            setResult(RESULT_OK, data);
        }
        finish();
    }

    @Override
    public void onBackPressed() { finishWithResult(false); }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("idx", index);
        if (player != null) out.putLong("pos", player.getCurrentPosition());
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (player != null) player.pause();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (player != null) { player.release(); player = null; }
        super.onDestroy();
    }

    private void hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        c.hide(WindowInsetsCompat.Type.systemBars());
    }

    // ---------------- utilidades ----------------
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private static String nz(String s) { return s == null ? "" : s; }
    private static String fmt(long ms) {
        long s = Math.max(0, ms / 1000);
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec) : String.format(Locale.ROOT, "%d:%02d", m, sec);
    }
}
