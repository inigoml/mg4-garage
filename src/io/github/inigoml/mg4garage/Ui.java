package io.github.inigoml.mg4garage;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Colours and widgets with the look of the car's launcher. */
final class Ui {
    static final int BACKGROUND = 0xFF0D1015;
    static final int CARD = 0xFF1B2028;
    static final int NEUTRAL = 0xFF2A303A;
    static final int WHITE = 0xFFF2F4F6;
    static final int DARK = 0xFF12161C;
    static final int GRAY = 0xFF9AA4B2;
    static final int GREEN = 0xFF4ADE80;
    static final int ORANGE = 0xFFFB923C;
    static final int AMBER = 0xFFFBBF24;
    static final int OK_TEXT = 0xFFA5D6A7;
    static final int ERROR_TEXT = 0xFFFFAB91;

    private Ui() {}

    static int dp(Activity a, float v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable box(Activity a, int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(a, radius));
        return g;
    }

    private static RippleDrawable pressable(Activity a, int color, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), box(a, color, radius), null);
    }

    static Button button(Activity a, String text, int color, float sp, View.OnClickListener onTap) {
        Button b = new Button(a);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(sp);
        b.setTextColor(color == WHITE ? DARK : WHITE);
        b.setGravity(Gravity.CENTER);
        b.setBackground(pressable(a, color, 14));
        b.setStateListAnimator(null);
        b.setMinHeight(dp(a, 56));
        b.setMinimumHeight(dp(a, 56));
        b.setPadding(dp(a, 20), dp(a, 10), dp(a, 20), dp(a, 10));
        b.setOnClickListener(onTap);
        return b;
    }

    static TextView text(Activity a, String s, float sp, int color) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    /** A centred line that shrinks if the translation does not fit. */
    static TextView autoSizeLabel(Activity a, String s, int maxSp, int color) {
        TextView t = text(a, s, maxSp, color);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(1);
        if (Build.VERSION.SDK_INT >= 26) {
            t.setAutoSizeTextTypeUniformWithConfiguration(12, maxSp, 1, TypedValue.COMPLEX_UNIT_SP);
        }
        return t;
    }

    static LinearLayout card(Activity a) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(box(a, CARD, 18));
        int m = dp(a, 14);
        l.setPadding(m, m, m, m);
        return l;
    }

    /** Big button with an arrow: up opens, down closes. The detail line is optional. */
    static LinearLayout action(Activity a, boolean opens, String name, String detail, int arrowDp, int maxSp,
            View.OnClickListener onTap) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setBackground(pressable(a, NEUTRAL, 14));
        int m = dp(a, 8);
        l.setPadding(m, m, m, m);
        l.setClickable(true);
        l.setFocusable(true);
        l.setOnClickListener(onTap);
        l.setContentDescription(detail == null ? name : name + ", " + detail);

        l.addView(new Arrow(a, opens), new LinearLayout.LayoutParams(dp(a, arrowDp), dp(a, arrowDp)));
        l.addView(autoSizeLabel(a, name, maxSp, WHITE), new LinearLayout.LayoutParams(-1, dp(a, maxSp * 1.5f)));
        if (detail != null) {
            l.addView(autoSizeLabel(a, detail, 18, GRAY), new LinearLayout.LayoutParams(-1, dp(a, 28)));
        }
        return l;
    }

    /** Arrow against a bar: the travel of the door. */
    private static final class Arrow extends View {
        private final boolean up;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Arrow(Context c, boolean up) {
            super(c);
            this.up = up;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.4f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(up ? GREEN : ORANGE);
        }

        @Override
        protected void onDraw(Canvas c) {
            c.scale(getWidth() / 24f, getHeight() / 24f);
            float bar = up ? 3 : 21, tip = up ? 7 : 17, tail = up ? 21 : 3;
            float wing = up ? tip + 6 : tip - 6;
            c.drawLine(4, bar, 20, bar, paint);
            c.drawLine(12, tail, 12, tip, paint);
            c.drawLine(12, tip, 6, wing, paint);
            c.drawLine(12, tip, 18, wing, paint);
        }
    }
}
