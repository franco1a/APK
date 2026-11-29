package com.franco.tvloader;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/** Pequeñas utilidades de diseño compartidas por todas las pantallas. */
final class Ui {
    private Ui() { }

    static final int ACCENT = 0xFF34D399;
    static final int BLUE = 0xFF60A5FA;
    static final int AMBER = 0xFFFBBF24;
    static final int PINK = 0xFFF472B6;
    static final int PURPLE = 0xFFA78BFA;
    static final int SLATE = 0xFF94A3B8;
    static final int DANGER = 0xFFF87171;
    static final int TEXT = 0xFFF3F6F9;
    static final int FAINT = 0xFF5B6878;

    private static final Interpolator DECEL = new DecelerateInterpolator(1.6f);

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** Al recibir el foco, el elemento crece un poco y se eleva: así se ve claro en una TV. */
    static void focus(View v, float scale) {
        focus(v, scale, null);
    }

    static void focus(View v, float scale, View.OnFocusChangeListener extra) {
        final float lift = dp(v.getContext(), 6);
        v.setOnFocusChangeListener((x, has) -> {
            x.animate().scaleX(has ? scale : 1f).scaleY(has ? scale : 1f)
                    .translationZ(has ? lift : 0f).setDuration(160).setInterpolator(DECEL).start();
            if (extra != null) extra.onFocusChange(x, has);
        });
    }

    /** Cuadro redondeado con el color de fondo suave y el ícono en color intenso. */
    static void tile(FrameLayout box, ImageView icon, int iconRes, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(box.getContext(), radiusDp));
        g.setColor((color & 0x00FFFFFF) | 0x26000000);
        g.setStroke(dp(box.getContext(), 1), (color & 0x00FFFFFF) | 0x33000000);
        box.setBackground(g);
        icon.setImageResource(iconRes);
        icon.setImageTintList(ColorStateList.valueOf(color));
    }

    static int typeColor(String name) {
        switch (Util.extensionOf(name)) {
            case "apk": case "apks": case "xapk": return ACCENT;
            case "zip": case "rar": case "7z": case "gz": case "tar": return AMBER;
            case "mp4": case "mkv": case "avi": case "mov": case "webm": case "m3u": case "m3u8": return PINK;
            case "mp3": case "m4a": case "flac": case "wav": case "ogg": return PURPLE;
            case "jpg": case "jpeg": case "png": case "gif": case "webp": return BLUE;
            default: return SLATE;
        }
    }

    static int typeIcon(String name) {
        switch (Util.extensionOf(name)) {
            case "apk": case "apks": case "xapk": return R.drawable.ic_android;
            case "zip": case "rar": case "7z": case "gz": case "tar": return R.drawable.ic_archive;
            case "mp4": case "mkv": case "avi": case "mov": case "webm": case "m3u": case "m3u8": return R.drawable.ic_movie;
            case "mp3": case "m4a": case "flac": case "wav": case "ogg": return R.drawable.ic_music;
            case "jpg": case "jpeg": case "png": case "gif": case "webp": return R.drawable.ic_image;
            default: return R.drawable.ic_file;
        }
    }

    /** Fila de lista con ícono, título, subtítulo y una etiqueta opcional. */
    static View row(Context c, ViewGroup parent, int icon, int color, String title, String sub, String badge) {
        View v = LayoutInflater.from(c).inflate(R.layout.row_item, parent, false);
        tile(v.findViewById(R.id.rowTile), v.findViewById(R.id.rowIcon), icon, color, 14);
        ((TextView) v.findViewById(R.id.rowTitle)).setText(title);
        TextView s = v.findViewById(R.id.rowSub);
        if (sub == null || sub.isEmpty()) s.setVisibility(View.GONE);
        else s.setText(sub);
        TextView b = v.findViewById(R.id.rowBadge);
        if (badge != null) {
            b.setVisibility(View.VISIBLE);
            b.setText(badge);
            b.setTextColor(color);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(c, 100));
            g.setColor((color & 0x00FFFFFF) | 0x22000000);
            b.setBackground(g);
        }
        focus(v, 1.015f);
        return v;
    }

    /** Botón con ícono y texto. style: Sheet.PRIMARY, Sheet.NORMAL o Sheet.DANGER. */
    @SuppressWarnings("deprecation")
    static View actionButton(Context c, ViewGroup parent, int icon, String label, int style) {
        View v = LayoutInflater.from(c).inflate(R.layout.btn_action, parent, false);
        ImageView i = v.findViewById(R.id.baIcon);
        TextView t = v.findViewById(R.id.baLabel);
        if (icon != 0) i.setImageResource(icon);
        else {
            i.setVisibility(View.GONE);
            ((ViewGroup.MarginLayoutParams) t.getLayoutParams()).leftMargin = 0;
        }
        t.setText(label);
        if (style == Sheet.PRIMARY) {
            v.setBackgroundResource(R.drawable.btn_accent_bg);
            ColorStateList on = c.getResources().getColorStateList(R.color.accent_fg);
            t.setTextColor(on);
            i.setImageTintList(on);
        } else if (style == Sheet.DANGER) {
            v.setBackgroundResource(R.drawable.btn_danger_bg);
            ColorStateList d = c.getResources().getColorStateList(R.color.danger_fg);
            t.setTextColor(d);
            i.setImageTintList(d);
        }
        focus(v, 1.05f);
        return v;
    }

    /** Los ScrollView son enfocables por defecto y "roban" el foco del control: lo evitamos. */
    static void unfocusableScrolls(View v) {
        if (v instanceof android.widget.ScrollView || v instanceof android.widget.HorizontalScrollView) {
            v.setFocusable(false);
            v.setFocusableInTouchMode(false);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) unfocusableScrolls(g.getChildAt(i));
        }
    }

    static void compact(View button) {
        int p = dp(button.getContext(), 12);
        button.setPadding(p, 0, p, 0);
        TextView t = button.findViewById(R.id.baLabel);
        t.setTextSize(16);
        ((ViewGroup.MarginLayoutParams) t.getLayoutParams()).leftMargin =
                button.findViewById(R.id.baIcon).getVisibility() == View.VISIBLE ? dp(button.getContext(), 8) : 0;
    }

    static void fadeIn(View v) {
        v.setAlpha(0f);
        v.setTranslationY(dp(v.getContext(), 14));
        v.animate().alpha(1f).translationY(0f).setDuration(240).setInterpolator(DECEL).start();
    }

    static void empty(Context c, ViewGroup parent, int icon, String title, String text) {
        View v = LayoutInflater.from(c).inflate(R.layout.empty_state, parent, false);
        tile(v.findViewById(R.id.emptyTile), v.findViewById(R.id.emptyIcon), icon, SLATE, 26);
        ((TextView) v.findViewById(R.id.emptyTitle)).setText(title);
        ((TextView) v.findViewById(R.id.emptyText)).setText(text);
        parent.addView(v);
    }
}
