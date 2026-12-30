package io.github.inigoml.mg4garage;

import android.util.DisplayMetrics;

/**
 * The same screens in a window over whatever is on the car's screen, centred. A preview. It is another
 * activity because only an activity declared translucent shows what is behind it.
 */
public final class WindowActivity extends MainActivity {
    @Override
    boolean isWindow() { return true; }

    @Override
    void onBuilt() {
        DisplayMetrics d = getResources().getDisplayMetrics();
        int[] size = Rules.windowSize(d.widthPixels, d.heightPixels, d.density);
        getWindow().setBackgroundDrawable(Ui.box(this, Ui.colors.background, 22));
        getWindow().setLayout(size[0], size[1]);
    }
}
