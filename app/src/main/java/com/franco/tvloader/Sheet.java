package com.franco.tvloader;

import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/**
 * Ventana flotante dentro de la app (descargas, menús, confirmaciones, errores).
 * Mientras está abierta, el foco del control remoto queda atrapado en ella.
 */
final class Sheet {
    static final int PRIMARY = 0, NORMAL = 1, DANGER = 2;

    static final class Btn {
        final String label;
        final int icon, style;
        final Runnable action;
        boolean keepOpen;

        Btn(String label, int icon, int style, Runnable action) {
            this.label = label;
            this.icon = icon;
            this.style = style;
            this.action = action;
        }

        Btn keepOpen() {
            keepOpen = true;
            return this;
        }
    }

    private final MainActivity a;
    private final View root, card;
    private final FrameLayout iconBox;
    private final ImageView icon;
    private final TextView title, message, stats;
    private final ProgressBar progress;
    private final LinearLayout buttons;

    private boolean visible;
    private Object owner;
    private Runnable onCancel;
    private View restoreFocus;

    Sheet(MainActivity a) {
        this.a = a;
        root = a.findViewById(R.id.sheetRoot);
        card = a.findViewById(R.id.sheetCard);
        iconBox = a.findViewById(R.id.sheetIconBox);
        icon = a.findViewById(R.id.sheetIcon);
        title = a.findViewById(R.id.sheetTitle);
        message = a.findViewById(R.id.sheetMessage);
        stats = a.findViewById(R.id.sheetStats);
        progress = a.findViewById(R.id.sheetProgress);
        buttons = a.findViewById(R.id.sheetButtons);
        root.setOnClickListener(v -> cancel());
        card.setOnClickListener(v -> { });
        int screen = a.getResources().getConfiguration().screenWidthDp;
        ViewGroup.LayoutParams lp = card.getLayoutParams();
        lp.width = Ui.dp(a, Math.min(580, screen - 32));
        card.setLayoutParams(lp);
    }

    Sheet open(int iconRes, int color, String t, String m) {
        owner = null;
        onCancel = null;
        if (!visible) {
            restoreFocus = a.getCurrentFocus();
            a.setBackgroundFocusBlocked(true);
            root.animate().cancel();
            root.setVisibility(View.VISIBLE);
            root.setAlpha(0f);
            card.setScaleX(0.94f);
            card.setScaleY(0.94f);
            root.animate().alpha(1f).setDuration(170).start();
            card.animate().scaleX(1f).scaleY(1f).setDuration(220)
                    .setInterpolator(new DecelerateInterpolator(1.8f)).start();
        }
        visible = true;
        ViewGroup.LayoutParams clp = card.getLayoutParams();
        clp.width = Ui.dp(a, Math.min(580, a.getResources().getConfiguration().screenWidthDp - 32));
        card.setLayoutParams(clp);
        Ui.tile(iconBox, icon, iconRes, color, 18);
        title.setText(t);
        setMessage(m);
        progress.setVisibility(View.GONE);
        stats.setVisibility(View.GONE);
        buttons.removeAllViews();
        return this;
    }

    Sheet owner(Object o) {
        owner = o;
        return this;
    }

    boolean isOwnedBy(Object o) {
        return visible && owner == o;
    }

    Sheet onCancel(Runnable r) {
        onCancel = r;
        return this;
    }

    void setMessage(String m) {
        message.setText(m);
        message.setVisibility(m == null || m.isEmpty() ? View.GONE : View.VISIBLE);
    }

    void setTitle(String t) {
        title.setText(t);
    }

    Sheet progress(boolean indeterminate, int permille) {
        progress.setVisibility(View.VISIBLE);
        progress.setIndeterminate(indeterminate);
        if (!indeterminate) progress.setProgress(permille);
        return this;
    }

    Sheet stats(String s) {
        stats.setText(s);
        stats.setVisibility(s == null || s.isEmpty() ? View.GONE : View.VISIBLE);
        return this;
    }

    Sheet buttons(boolean vertical, Btn... list) {
        buttons.removeAllViews();
        int count = 0;
        for (Btn b : list) if (b != null) count++;
        if (vertical && count > 4 && a.getResources().getConfiguration().screenWidthDp >= 720) {
            return grid(list);
        }
        if (!vertical && a.getResources().getConfiguration().screenWidthDp < 520) vertical = true;
        buttons.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        int gap = Ui.dp(a, 10);
        View first = null;
        for (int i = 0; i < list.length; i++) {
            Btn b = list[i];
            if (b == null) continue;
            View v = Ui.actionButton(a, buttons, b.icon, b.label, b.style);
            LinearLayout.LayoutParams lp = vertical
                    ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 58))
                    : new LinearLayout.LayoutParams(0, Ui.dp(a, 58), 1f);
            if (vertical) lp.bottomMargin = gap;
            else if (i > 0) lp.leftMargin = gap;
            if (vertical && b.style != PRIMARY) ((LinearLayout) v).setGravity(android.view.Gravity.CENTER_VERTICAL);
            v.setOnClickListener(x -> {
                if (!b.keepOpen) dismiss();
                if (b.action != null) b.action.run();
            });
            buttons.addView(v, lp);
            if (first == null) first = v;
        }
        if (first != null) {
            final View f = first;
            f.post(f::requestFocus);
        }
        return this;
    }

    /** Muchas opciones: dos columnas para que todo quepa en una pantalla de TV. */
    private Sheet grid(Btn... list) {
        buttons.setOrientation(LinearLayout.VERTICAL);
        ViewGroup.LayoutParams clp = card.getLayoutParams();
        clp.width = Ui.dp(a, Math.min(760, a.getResources().getConfiguration().screenWidthDp - 32));
        card.setLayoutParams(clp);
        int gap = Ui.dp(a, 10);
        LinearLayout row = null;
        View first = null;
        int col = 0;
        for (Btn b : list) {
            if (b == null) continue;
            if (col % 2 == 0) {
                row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setClipChildren(false);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = gap;
                buttons.addView(row, rlp);
            }
            View v = Ui.actionButton(a, row, b.icon, b.label, b.style);
            ((LinearLayout) v).setGravity(android.view.Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(a, 58), 1f);
            if (col % 2 == 1) lp.leftMargin = gap;
            v.setOnClickListener(x -> {
                if (!b.keepOpen) dismiss();
                if (b.action != null) b.action.run();
            });
            row.addView(v, lp);
            if (first == null) first = v;
            col++;
        }
        if (col % 2 == 1 && row != null) row.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        if (first != null) {
            final View f = first;
            f.post(f::requestFocus);
        }
        return this;
    }

    void dismiss() {
        if (!visible) return;
        visible = false;
        owner = null;
        onCancel = null;
        root.animate().alpha(0f).setDuration(150).withEndAction(() -> {
            if (!visible) root.setVisibility(View.GONE);
        }).start();
        a.setBackgroundFocusBlocked(false);
        View r = restoreFocus;
        restoreFocus = null;
        if (r != null && r.isShown() && r.isFocusable()) r.requestFocus();
        else a.focusCurrentPanel();
    }

    /** Atrás o clic fuera de la ventana. */
    void cancel() {
        Runnable c = onCancel;
        dismiss();
        if (c != null) c.run();
    }

    boolean isShowing() {
        return visible;
    }
}
