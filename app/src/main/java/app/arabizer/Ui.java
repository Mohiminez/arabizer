package app.arabizer;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** عناصر الواجهة المشتركة بأسلوب الزجاج. */
final class Ui {
    static final int[][] THEMES = {
            {0xFF6C5CE7, 0xFF3B82F6}, {0xFF10B981, 0xFF06B6D4},
            {0xFFF97316, 0xFFEF4444}, {0xFFEC4899, 0xFF8B5CF6}};
    static final String[] THEME_NAMES = {"بنفسجي", "أخضر", "ناري", "وردي"};

    static int ACCENT = THEMES[0][0], ACCENT2 = THEMES[0][1];
    static final int CARD = 0xFF1A1F35, SOFT = 0xFF272E4A, MUTED = 0xFFB4BBD6, GOOD = 0xFF34D399;
    static boolean haptics = true, motion = true, glassFx = true;
    /** حالة شيدر الزجاج: 0 لم يُجرَّب، 1 يعمل، 2 فشل فنرجع للرسم الاحتياطي. */
    static int shaderState;
    static boolean shaderBroken;
    static String shaderError = "";
    private static final java.util.ArrayList<java.lang.ref.WeakReference<GlassDrawable>> GLASS =
            new java.util.ArrayList<>();

    static void registerGlass(GlassDrawable d) {
        GLASS.add(new java.lang.ref.WeakReference<>(d));
    }

    /** إعادة رسم كل الأسطح الزجاجية (الخلفية تحركت أو تمرّرت الصفحة). */
    static void invalidateGlass() {
        for (int i = GLASS.size() - 1; i >= 0; i--) {
            GlassDrawable d = GLASS.get(i).get();
            if (d == null) GLASS.remove(i);
            else d.invalidateSelf();
        }
    }

    static String glassStatus() {
        if (!glassFx) return "الزجاج: مبسّط (مطفي من الإعدادات)";
        if (Build.VERSION.SDK_INT < 33) return "الزجاج: مبسّط (يحتاج أندرويد 13+ للانكسار الحقيقي)";
        if (shaderState == 1) return "الزجاج: انكسار حقيقي ✓";
        if (shaderState == 2) return "الزجاج: مبسّط (فشل الشيدر: " + shaderError + ")";
        return "الزجاج: قيد التحميل";
    }

    /** يقرأ اللون والخيارات المحفوظة. */
    static void load(Context c) {
        SharedPreferences p = Settings.of(c);
        int i = Math.max(0, Math.min(THEMES.length - 1, p.getInt("theme", 0)));
        ACCENT = THEMES[i][0];
        ACCENT2 = THEMES[i][1];
        haptics = p.getBoolean("haptics", true);
        motion = p.getBoolean("motion", !GlassBackground.lowEnd(c));
        glassFx = p.getBoolean("glassfx", true);
    }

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

    static Drawable glass(Context c, int radius) {
        return new GlassDrawable(dp(c, radius), Math.max(2f, dp(c, 1) * 1.4f), true);
    }

    /** تدرج اللون الرئيسي مع لمعة زجاجية فوقه. */
    static Drawable glassGradient(Context c, int radius) {
        return new LayerDrawable(new Drawable[]{gradient(c, radius),
                new GlassDrawable(dp(c, radius), Math.max(2f, dp(c, 1) * 1.4f), false)});
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout card(Context c, LinearLayout parent) {
        LinearLayout card = column(c);
        card.setBackground(glass(c, 34)); // زوايا كبيرة مثل آيفون
        int pad = dp(c, 16);
        card.setPadding(pad, pad, pad, pad);
        add(parent, card, 12);
        return card;
    }

    /** كارت ينفتح وينطوي بالضغط على عنوانه. */
    static void collapsible(LinearLayout card) {
        if (card.getChildCount() < 2 || !(card.getChildAt(0) instanceof android.widget.TextView)) return;
        android.widget.TextView title = (android.widget.TextView) card.getChildAt(0);
        String name = title.getText().toString();
        for (int i = 1; i < card.getChildCount(); i++) card.getChildAt(i).setVisibility(View.GONE);
        title.setText(name + "  ▾");
        title.setMinHeight(dp(card.getContext(), 40));
        title.setOnClickListener(v -> {
            boolean open = card.getChildAt(1).getVisibility() != View.VISIBLE;
            for (int i = 1; i < card.getChildCount(); i++) {
                card.getChildAt(i).setVisibility(open ? View.VISIBLE : View.GONE);
            }
            title.setText(name + (open ? "  ▴" : "  ▾"));
        });
    }

    static void add(LinearLayout parent, View child, int top) {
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

    private static Typeface family;

    /** خط تجوال لكل النصوص (يحافظ على العريض). */
    static void applyFont(View v) {
        if (family == null) {
            try {
                family = v.getResources().getFont(R.font.tajawal);
            } catch (Exception e) {
                return;
            }
        }
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            Typeface cur = t.getTypeface();
            boolean bold = cur != null && cur.isBold();
            t.setTypeface(Typeface.create(family, bold ? Typeface.BOLD : Typeface.NORMAL));
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) applyFont(g.getChildAt(i));
        }
    }

    static void tick(View v) {
        if (haptics) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
    }

    /** ضغطة تصغّر العنصر قليلاً ويرجع بنطّة. */
    static void feel(View v) {
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (motion) view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.animate().scaleX(1f).scaleY(1f).setDuration(motion ? 280 : 0)
                            .setInterpolator(new OvershootInterpolator(2.5f)).start();
                    break;
                default:
            }
            return false;
        });
    }

    /** عناصر الصفحة تطلع واحد بعد واحد. */
    static void reveal(LinearLayout page) {
        if (!motion) return;
        for (int i = 0; i < page.getChildCount(); i++) {
            View v = page.getChildAt(i);
            v.setAlpha(0f);
            v.setTranslationY(dp(page.getContext(), 28));
            v.animate().alpha(1f).translationY(0f).setStartDelay(Math.min(i, 8) * 55L)
                    .setDuration(380).setInterpolator(new DecelerateInterpolator(1.6f)).start();
        }
    }

    static final class GlassButton extends Button {
        GlassButton(Context c) {
            super(c);
        }

        @Override
        public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            setAlpha(enabled ? 1f : 0.45f);
        }
    }

    static Button button(LinearLayout parent, String label, boolean primary, Runnable action) {
        Context c = parent.getContext();
        Button b = new GlassButton(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTextColor(Color.WHITE);
        b.setGravity(Gravity.CENTER);
        b.setStateListAnimator(null);
        b.setMinHeight(dp(c, 52));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44FFFFFF),
                primary ? glassGradient(c, 28) : glass(c, 28), round(c, 0xFFFFFFFF, 28)));
        feel(b);
        b.setOnClickListener(v -> {
            tick(v);
            action.run();
        });
        add(parent, b, 10);
        return b;
    }

    /** نافذة زجاجية: تغبّش ما خلفها على أندرويد 12+، وإلا خلفية شبه معتمة. */
    static void glassDialog(Dialog dialog) {
        Window w = dialog.getWindow();
        if (w == null) return;
        boolean blur = Build.VERSION.SDK_INT >= 31
                && dialog.getContext().getSystemService(WindowManager.class).isCrossWindowBlurEnabled();
        w.setBackgroundDrawable(new ColorDrawable(blur ? 0xA8090C18 : 0xF5090C18));
        if (blur) {
            w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.setBlurBehindRadius(40);
            w.setAttributes(lp);
            w.setBackgroundBlurRadius(90);
        }
    }
}
