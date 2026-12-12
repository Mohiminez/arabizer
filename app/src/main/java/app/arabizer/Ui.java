package app.arabizer;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** عناصر الواجهة المشتركة. */
final class Ui {
    static final int CARD = 0xFF1A1F35, ACCENT = 0xFF6C5CE7, ACCENT2 = 0xFF3B82F6,
            SOFT = 0xFF272E4A, MUTED = 0xFFA5ADCB, GOOD = 0xFF34D399;

    static int dp(Context c, int value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable round(Context c, int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radius));
        return d;
    }

    static GradientDrawable gradient(Context c, int radius) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{ACCENT, ACCENT2});
        d.setCornerRadius(dp(c, radius));
        return d;
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout card(Context c, LinearLayout parent) {
        LinearLayout card = column(c);
        card.setBackground(round(c, CARD, 18));
        int pad = dp(c, 16);
        card.setPadding(pad, pad, pad, pad);
        add(parent, card, 12);
        return card;
    }

    static void add(LinearLayout parent, android.view.View child, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(parent.getContext(), top);
        parent.addView(child, p);
    }

    static TextView text(LinearLayout parent, String value, int size, int color) {
        TextView t = new TextView(parent.getContext());
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        add(parent, t, 4);
        return t;
    }

    static TextView title(LinearLayout parent, String value) {
        TextView t = text(parent, value, 17, Color.WHITE);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    static Button button(LinearLayout parent, String label, boolean primary, Runnable action) {
        Context c = parent.getContext();
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTextColor(Color.WHITE);
        b.setGravity(Gravity.CENTER);
        b.setStateListAnimator(null);
        b.setMinHeight(dp(c, 52));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55FFFFFF),
                primary ? gradient(c, 14) : round(c, SOFT, 14), null));
        b.setOnClickListener(v -> action.run());
        add(parent, b, 10);
        return b;
    }
}
