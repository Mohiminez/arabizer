package app.arabizer;

import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** ترتيب الرئيسية: زر كبير لترجمة الشاشة، ومربعين للتعريب، وقاموسي بتبويب لحاله. */
final class Home {
    private Home() {}

    static void arrange(ViewGroup home, ViewGroup middle, ViewGroup settings) {
        // القاموس ينتقل للتبويب الوسط، وخيارات الشاشة للإعدادات
        View screen = middle.getChildCount() > 0 ? middle.getChildAt(0) : null;
        View words = null;
        for (int i = 0; i < settings.getChildCount(); i++) {
            View card = settings.getChildAt(i);
            if (find(card, "قاموسي", TextView.class) != null) words = card;
        }
        Button start = (Button) find(screen, "الزر العائم", Button.class);
        if (words != null) {
            settings.removeView(words);
            middle.addView(words, 0);
        }
        if (screen instanceof LinearLayout) {
            middle.removeView(screen);
            View title = ((LinearLayout) screen).getChildAt(0);
            if (title instanceof TextView) ((TextView) title).setText("خيارات ترجمة الشاشة");
            settings.addView(screen, 0);
        }
        for (int i = 0; i < settings.getChildCount(); i++) {
            if (settings.getChildAt(i) instanceof LinearLayout) Ui.collapsible((LinearLayout) settings.getChildAt(i));
        }

        View app = find(home, "مثبتة", Button.class), file = find(home, "XAPK", Button.class);
        if (app != null && file != null && app.getParent() == file.getParent()) {
            LinearLayout card = (LinearLayout) app.getParent();
            int at = card.indexOfChild(app);
            card.removeView(app);
            card.removeView(file);
            LinearLayout row = new LinearLayout(card.getContext());
            ((Button) app).setText("عرّب تطبيق");
            ((Button) file).setText("عرّب ملف");
            for (View tile : new View[]{app, file}) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(card.getContext(), 88), 1);
                p.setMarginEnd(Ui.dp(card.getContext(), 8));
                row.addView(tile, p);
            }
            card.addView(row, at);
            icon((Button) app, R.drawable.act_app);
            icon((Button) file, R.drawable.act_file);
            // المفاتيح تنطوي بكارت لحالها حتى تبقى الرئيسية نظيفة
            LinearLayout options = Ui.card(home.getContext(), (LinearLayout) home);
            Ui.text(options, "خيارات التعريب", 17, 0xFFFFFFFF);
            while (card.getChildCount() > at + 1) {
                View option = card.getChildAt(at + 1);
                card.removeView(option);
                options.addView(option);
            }
            Ui.collapsible(options);
            home.removeView(options);
            home.addView(options, home.indexOfChild(card) + 1);
        }
        for (int i = 0; i < home.getChildCount(); i++) {
            View card = home.getChildAt(i);
            if (card instanceof LinearLayout && find(card, "صحّح الترجمة", TextView.class) != null) {
                Ui.collapsible((LinearLayout) card);
            }
        }
        if (start != null && home instanceof LinearLayout) {
            LinearLayout top = new LinearLayout(home.getContext());
            top.setOrientation(LinearLayout.VERTICAL);
            Button big = Ui.button(top, "ترجم الشاشة\nألعاب ومانغا، بضغطة وحدة", true, start::performClick);
            big.setTextSize(20);
            icon(big, R.drawable.act_screen);
            big.setMinHeight(Ui.dp(home.getContext(), 128));
            android.content.Context c = home.getContext();
            LinearLayout row = new LinearLayout(c);
            tile(row, R.drawable.act_image, "ترجم صورة", () -> c.startActivity(
                    new android.content.Intent(c, ShareActivity.class).putExtra("pick", true)));
            tile(row, R.drawable.act_paste, "ترجم المنسوخ", () -> {
                android.content.ClipData clip = c.getSystemService(android.content.ClipboardManager.class)
                        .getPrimaryClip();
                CharSequence text = clip == null || clip.getItemCount() == 0
                        ? null : clip.getItemAt(0).coerceToText(c);
                if (text == null || text.toString().trim().isEmpty()) {
                    android.widget.Toast.makeText(c, "انسخ نص أولاً", android.widget.Toast.LENGTH_SHORT).show();
                } else {
                    c.startActivity(new android.content.Intent(c, ShareActivity.class)
                            .putExtra(android.content.Intent.EXTRA_TEXT, text.toString()));
                }
            });
            top.addView(row);
            home.addView(top, 0);
        }
    }

    private static void icon(Button b, int drawable) {
        b.setCompoundDrawablesWithIntrinsicBounds(0, drawable, 0, 0);
        b.setGravity(android.view.Gravity.CENTER);
        b.setPadding(0, Ui.dp(b.getContext(), 12), 0, Ui.dp(b.getContext(), 8));
    }

    private static void tile(LinearLayout row, int drawable, String label, Runnable action) {
        Button b = Ui.button(row, label, false, action);
        icon(b, drawable);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(row.getContext(), 88), 1);
        p.setMargins(0, Ui.dp(row.getContext(), 8), Ui.dp(row.getContext(), 8), Ui.dp(row.getContext(), 8));
        b.setLayoutParams(p);
    }

    private static View find(View root, String text, Class<?> type) {
        if (type.isInstance(root) && ((TextView) root).getText().toString().contains(text)) return root;
        if (root instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
                View found = find(((ViewGroup) root).getChildAt(i), text, type);
                if (found != null) return found;
            }
        }
        return null;
    }
}
