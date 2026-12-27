package app.arabizer;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;

/** حركات الزر العائم: دخول بارتداد، نبض وهو يترجم، ونطّة لما يخلص. التصغير فقط حتى ما ينقص. */
final class Fx {
    private Fx() {}

    static void attach(TextView bubble) {
        ObjectAnimator pulse = ObjectAnimator.ofPropertyValuesHolder(bubble,
                PropertyValuesHolder.ofFloat("scaleX", 1f, 0.78f),
                PropertyValuesHolder.ofFloat("scaleY", 1f, 0.78f),
                PropertyValuesHolder.ofFloat("alpha", 1f, 0.6f));
        pulse.setDuration(450);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pop(bubble, 0.2f);
        bubble.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override
            public void afterTextChanged(Editable s) {
                pulse.cancel();
                bubble.setAlpha(1f);
                if (s.toString().equals("…")) pulse.start();
                else pop(bubble, 0.7f);
            }
        });
    }

    private static void pop(TextView v, float from) {
        v.setScaleX(from);
        v.setScaleY(from);
        v.animate().scaleX(1f).scaleY(1f).setDuration(280).setInterpolator(new OvershootInterpolator(1.2f));
    }
}
