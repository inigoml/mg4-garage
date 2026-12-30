package io.github.inigoml.mg4garage;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Bundle;
import android.os.Environment;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Tabs for the connection (login or token), the doors, when to open (Wi-Fi, distance), the look (button
 * side, theme, window mode, language) and About; typed in, chosen from Home Assistant or imported from
 * garage.json.
 */
public final class SettingsActivity extends Activity {
    private static final String FILE_NAME = "garage.json";
    /** Also read: the name version 1.1 asked for. */
    private static final String[] FILE_NAMES = {FILE_NAME, "garaje.json"};
    private static final int REQUEST_STORAGE = 1;
    private static final int PICK_FILE = 2;
    private static final int REQUEST_LOCATION = 3;
    private static final int LOGIN = 4;
    private static final int MAX_FILE_SIZE = 16_384;

    private static final String STATE_TAB = "tab";
    private static final int TEXT = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;

    private final Button[] tabs = new Button[Rules.Tab.values().length];
    private final LinearLayout[] pages = new LinearLayout[Rules.Tab.values().length];
    private Rules.Tab tab = Rules.Tab.CONNECTION;
    private ScrollView scroll;
    private AboutPage about;
    private int gap;
    private EditText url, token, open, close, wifi, distance;
    private final EditText[] doorName = new EditText[2], doorId = new EditText[2], doorState = new EditText[2];
    private final EditText[] doorOpen = new EditText[2], doorClose = new EditText[2];
    /** Theme the screen was built with. */
    private boolean dark;
    private Button themeAuto, themeLight, themeDark, fullScreen, windowMode;
    /** Everything of one door, and inside it what only makes sense with two. */
    private final LinearLayout[] doorBox = new LinearLayout[2], pairBox = new LinearLayout[2];
    private Button left, right, oneDoor, twoDoors, login;
    private TextView status;
    /** So that Android keeps what was typed when the language changes. */
    private int nextId = 1000;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Texts.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        setTheme(Ui.applyTheme(this, false));
        dark = Ui.wantsDark(this);
        super.onCreate(b);
        gap = Ui.dp(this, 12);
        about = new AboutPage(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(gap, gap, gap, gap);
        root.addView(header());

        status = Ui.text(this, "", 20, Ui.colors.muted);
        status.setPadding(gap / 2, gap / 2, gap / 2, gap / 2);
        root.addView(status);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        connectionPage(page(content, Rules.Tab.CONNECTION));
        doorsPage(page(content, Rules.Tab.DOORS));
        safetyPage(page(content, Rules.Tab.SAFETY));
        lookPage(page(content, Rules.Tab.LOOK));
        LinearLayout row = row(page(content, Rules.Tab.ABOUT));
        about.build(card(row, 1), card(row, 1));

        scroll = new ScrollView(this);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        show(AppSettings.load(this));
        // Kept when the screen is drawn again after changing the theme or the language.
        String kept = b == null ? null : b.getString(STATE_TAB);
        showTab(kept == null ? Rules.Tab.CONNECTION : Rules.Tab.valueOf(kept));
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_TAB, tab.name());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (AboutPage.INSTALL_STATUS.equals(i.getAction())) {
            showTab(Rules.Tab.ABOUT);
            about.installStatus(i);
        }
    }

    /** Back, the tabs and Save. */
    private View header() {
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(Ui.button(this, getString(R.string.back), Ui.colors.neutral, 18, v -> finish()));

        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(Ui.box(this, Ui.colors.card, 18));
        bar.setPadding(gap / 3, gap / 3, gap / 3, gap / 3);
        int[] names = {R.string.tab_connection, R.string.tab_doors, R.string.tab_safety, R.string.tab_look,
                R.string.tab_about};
        for (Rules.Tab t : Rules.Tab.values()) {
            Button button = Ui.button(this, getString(names[t.ordinal()]), Ui.colors.card, 18, v -> {
                say("", Ui.colors.muted);
                showTab(t);
            });
            button.setPadding(gap / 2, gap / 2, gap / 2, gap / 2);
            button.setMaxLines(1);
            tabs[t.ordinal()] = button;
            bar.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.leftMargin = gap;
        p.rightMargin = gap;
        header.addView(bar, p);

        header.addView(Ui.button(this, getString(R.string.save), Ui.colors.text, 18, v -> saveAndShow()));
        return header;
    }

    private void showTab(Rules.Tab t) {
        tab = t;
        for (int i = 0; i < pages.length; i++) {
            pages[i].setVisibility(i == t.ordinal() ? View.VISIBLE : View.GONE);
            paintOption(tabs[i], i == t.ordinal());
        }
        // The tab not chosen is flat on the bar.
        for (int i = 0; i < tabs.length; i++) {
            if (i != t.ordinal()) tabs[i].getBackground().setTint(Ui.colors.card);
        }
        scroll.scrollTo(0, 0);
        if (t == Rules.Tab.ABOUT) about.shown();
    }

    private void connectionPage(LinearLayout page) {
        LinearLayout row = row(page);
        LinearLayout access = card(row, 2);
        url = field(access, R.string.url_label, TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        login = Ui.button(this, getString(R.string.log_in), Ui.colors.text, 18, v -> loginOrOut());
        addSpaced(access, login);
        token = field(access, R.string.token_label, TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout tools = card(row, 1);
        wide(tools, getString(R.string.test_connection), this::testConnection);
        wide(tools, getString(R.string.import_json), this::importJson);
    }

    private void doorsPage(LinearLayout page) {
        LinearLayout both = wideCard(page);
        both.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout number = column(both, 0);
        number.addView(Ui.text(this, getString(R.string.doors_label), 16, Ui.colors.muted));
        LinearLayout counts = new LinearLayout(this);
        oneDoor = option(counts, "1", Ui.colors.neutral, () -> chooseDoorCount(1));
        twoDoors = option(counts, "2", Ui.colors.neutral, () -> chooseDoorCount(2));
        number.addView(counts);
        open = chooser(column(both, 1), getString(R.string.script_open_label), true);
        close = chooser(column(both, 1), getString(R.string.script_close_label), true);

        LinearLayout row = row(page);
        for (int i = 0; i < 2; i++) {
            String n = String.valueOf(i + 1);
            doorBox[i] = card(row, 1);
            doorName[i] = field(doorBox[i], getString(R.string.door_name_label, n), TEXT);
            doorState[i] = chooser(doorBox[i], getString(R.string.door_state_label, n), false);
            pairBox[i] = box(doorBox[i]);
            doorOpen[i] = chooser(pairBox[i], getString(R.string.door_open_label, n), true);
            doorClose[i] = chooser(pairBox[i], getString(R.string.door_close_label, n), true);
            doorId[i] = field(pairBox[i], getString(R.string.door_id_label, n), TEXT);
        }
    }

    private void safetyPage(LinearLayout page) {
        LinearLayout row = row(page);
        LinearLayout home = card(row, 1);
        wifi = field(home, R.string.wifi_label, TEXT);
        wide(home, getString(R.string.add_wifi), this::addWifi);
        distance = field(card(row, 1), R.string.distance_label, InputType.TYPE_CLASS_NUMBER);
    }

    private void lookPage(LinearLayout page) {
        LinearLayout row = row(page);
        LinearLayout first = card(row, 1);
        first.addView(Ui.text(this, getString(R.string.side_label), 16, Ui.colors.muted));
        LinearLayout sides = new LinearLayout(this);
        left = action(sides, R.string.left, Ui.colors.neutral, () -> chooseSide("left"));
        right = action(sides, R.string.right, Ui.colors.neutral, () -> chooseSide("right"));
        addSpaced(first, sides);
        first.addView(Ui.text(this, getString(R.string.theme_label), 16, Ui.colors.muted));
        LinearLayout themes = new LinearLayout(this);
        themeAuto = action(themes, R.string.theme_auto, Ui.colors.neutral, () -> chooseTheme("auto"));
        themeLight = action(themes, R.string.theme_light, Ui.colors.neutral, () -> chooseTheme("light"));
        themeDark = action(themes, R.string.theme_dark, Ui.colors.neutral, () -> chooseTheme("dark"));
        addSpaced(first, themes);
        AppSettings current = AppSettings.load(this);
        if (current.theme.equals("auto")) {
            // What the car says, so that it can be seen whether automatic follows it.
            addSpaced(first, Ui.text(this, carTheme(), 16, Ui.colors.muted));
        }

        LinearLayout second = card(row, 1);
        second.addView(Ui.text(this, getString(R.string.screen_label), 16, Ui.colors.muted));
        LinearLayout screens = new LinearLayout(this);
        fullScreen = action(screens, R.string.full_screen, Ui.colors.neutral, () -> chooseWindowed(false));
        windowMode = action(screens, R.string.window_preview, Ui.colors.neutral, () -> chooseWindowed(true));
        addSpaced(second, screens);
        second.addView(Ui.text(this, getString(R.string.language_label), 16, Ui.colors.muted));
        String choice = getString(R.string.car_language);
        for (int i = 0; i < Rules.LANGUAGES.length; i++) {
            if (Rules.LANGUAGES[i].equals(current.language)) choice = Texts.NAMES[i];
        }
        addSpaced(second, Ui.button(this, choice + "  ▾", Ui.colors.neutral, 18, v -> chooseLanguage()));
    }

    /** What one tab shows. */
    private LinearLayout page(LinearLayout content, Rules.Tab t) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        content.addView(l, new LinearLayout.LayoutParams(-1, -2));
        pages[t.ordinal()] = l;
        return l;
    }

    /** Cards side by side, as tall as the tallest. */
    private LinearLayout row(LinearLayout page) {
        LinearLayout l = new LinearLayout(this);
        l.setBaselineAligned(false);
        page.addView(l, new LinearLayout.LayoutParams(-1, -2));
        return l;
    }

    private LinearLayout card(LinearLayout row, int weight) {
        LinearLayout card = Ui.card(this);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, weight);
        p.setMargins(gap / 2, 0, gap / 2, gap);
        row.addView(card, p);
        return card;
    }

    /** A card as wide as the page. */
    private LinearLayout wideCard(LinearLayout page) {
        LinearLayout card = Ui.card(this);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(gap / 2, 0, gap / 2, gap);
        page.addView(card, p);
        return card;
    }

    private LinearLayout column(LinearLayout row, int weight) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(weight == 0 ? -2 : 0, -2, weight);
        p.rightMargin = gap;
        row.addView(l, p);
        return l;
    }

    private void wide(LinearLayout parent, String name, Runnable onRun) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = gap / 2;
        p.bottomMargin = gap / 2;
        parent.addView(Ui.button(this, name, Ui.colors.neutral, 18, v -> onRun.run()), p);
    }

    private void addSpaced(LinearLayout fields, View v) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.topMargin = gap / 2;
        p.bottomMargin = gap;
        fields.addView(v, p);
    }

    private LinearLayout box(LinearLayout parent) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        parent.addView(l, new LinearLayout.LayoutParams(-1, -2));
        return l;
    }

    private Button action(LinearLayout row, int name, int color, Runnable onRun) {
        return option(row, getString(name), color, onRun);
    }

    private Button option(LinearLayout row, String name, int color, Runnable onRun) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.rightMargin = Ui.dp(this, 12);
        Button b = Ui.button(this, name, color, 18, v -> onRun.run());
        row.addView(b, p);
        return b;
    }

    /** A field that can be typed or chosen from what Home Assistant has. */
    private EditText chooser(LinearLayout fields, String name, boolean forAction) {
        fields.addView(Ui.text(this, name, 16, Ui.colors.muted));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        EditText e = input(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        row.addView(e, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(Ui.button(this, getString(R.string.choose), Ui.colors.neutral, 18,
                v -> choose(name, e, forAction)));
        fields.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return e;
    }

    private EditText field(LinearLayout fields, int name, int type) {
        return field(fields, getString(name), type);
    }

    private EditText field(LinearLayout fields, String name, int type) {
        fields.addView(Ui.text(this, name, 16, Ui.colors.muted));
        EditText e = input(type);
        fields.addView(e, new LinearLayout.LayoutParams(-1, -2));
        return e;
    }

    private EditText input(int type) {
        EditText e = new EditText(this);
        e.setId(nextId++);
        e.setInputType(type);
        e.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_DONE);
        e.setSingleLine(true);
        e.setTextSize(20);
        e.setGravity(Gravity.CENTER_VERTICAL);
        e.setTextColor(Ui.colors.text);
        e.setHintTextColor(Ui.colors.muted);
        return e;
    }

    private void show(AppSettings a) {
        url.setText(a.url);
        showConnection(a);
        open.setText(a.openAll);
        close.setText(a.closeAll);
        for (int i = 0; i < 2; i++) {
            doorName[i].setText(a.doorName[i]);
            doorId[i].setText(a.doorId[i]);
            doorState[i].setText(a.doorState[i]);
            doorOpen[i].setText(a.doorOpen[i]);
            doorClose[i].setText(a.doorClose[i]);
        }
        showDoorCount(a.doorCount);
        wifi.setText(a.homeWifi);
        distance.setText(String.valueOf(a.maxDistance));
        highlightSide(a.buttonSide);
        paintOption(themeAuto, a.theme.equals("auto"));
        paintOption(themeLight, a.theme.equals("light"));
        paintOption(themeDark, a.theme.equals("dark"));
        paintOption(fullScreen, !a.windowed);
        paintOption(windowMode, a.windowed);
    }

    private String carTheme() {
        int night = Resources.getSystem().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        if (night == Configuration.UI_MODE_NIGHT_UNDEFINED) return getString(R.string.theme_auto_unknown);
        return getString(R.string.theme_auto_now,
                getString(night == Configuration.UI_MODE_NIGHT_YES ? R.string.theme_dark : R.string.theme_light));
    }

    /** Saved at once; the screen is drawn again with the new colours. */
    private void chooseTheme(String theme) {
        AppSettings a = AppSettings.load(this);
        a.theme = theme;
        a.save(this);
        recreate();
    }

    /** Saved at once; it shows when going back. */
    private void chooseWindowed(boolean windowed) {
        AppSettings a = AppSettings.load(this);
        a.windowed = windowed;
        a.save(this);
        paintOption(fullScreen, !windowed);
        paintOption(windowMode, windowed);
    }

    /** The car switched between day and night. */
    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (Ui.wantsDark(this) != dark) recreate();
    }

    private void showConnection(AppSettings a) {
        // The saved token is never shown again.
        token.setText("");
        token.setHint(!a.refreshToken.isEmpty() ? R.string.token_logged_in
                : a.token.isEmpty() ? R.string.token_unset : R.string.token_saved);
        login.setText(a.refreshToken.isEmpty() ? R.string.log_in : R.string.log_out);
    }

    private void loginOrOut() {
        AppSettings a = AppSettings.load(this);
        if (!a.refreshToken.isEmpty()) {
            String server = a.url, refresh = a.refreshToken;
            a.refreshToken = "";
            a.save(this);
            showConnection(a);
            say("", Ui.colors.muted);
            // Best effort: with no connection the login expires on its own.
            new Thread(() -> HaAuth.logout(server, refresh, 8_000, 8_000)).start();
            return;
        }
        try {
            String address = Rules.url(url.getText().toString());
            startActivityForResult(new Intent(this, LoginActivity.class)
                    .putExtra(LoginActivity.EXTRA_URL, address), LOGIN);
        } catch (Rules.Invalid e) {
            say(Texts.invalid(this, e), Ui.colors.errorText);
        }
    }

    /** Lists what Home Assistant has for a field and saves the one that is picked. */
    private void choose(String title, EditText target, boolean forAction) {
        AppSettings a;
        try {
            a = readConnection();
        } catch (Rules.Invalid e) {
            say(Texts.invalid(this, e), Ui.colors.errorText);
            return;
        }
        say(getString(R.string.loading), Ui.colors.muted);
        new Thread(() -> {
            HaClient.Response r = a.client().entities();
            List<EntityList.Entry> found = r.ok() ? EntityList.choose(r.body, forAction) : null;
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                if (found == null) {
                    // An answer that cannot be read is reported like any other error of the server.
                    say(r.ok() ? getString(R.string.error_other, String.valueOf(r.code)) : Texts.message(this, r),
                            Ui.colors.errorText);
                } else if (found.isEmpty()) {
                    say(getString(R.string.no_entities), Ui.colors.errorText);
                } else {
                    say("", Ui.colors.muted);
                    String[] names = new String[found.size()];
                    for (int i = 0; i < names.length; i++) names[i] = found.get(i).label();
                    new AlertDialog.Builder(this)
                            .setTitle(title)
                            .setItems(names, (d, which) -> {
                                target.setText(found.get(which).id);
                                save();
                            })
                            .setNegativeButton(R.string.cancel, null)
                            .show();
                }
            });
        }).start();
    }

    /** Side and language are saved as soon as they are chosen, without pressing Save. */
    private void chooseSide(String side) {
        AppSettings a = AppSettings.load(this);
        a.buttonSide = side;
        a.save(this);
        highlightSide(side);
    }

    /** Saved at once, like the side: it changes which fields there are. */
    private void chooseDoorCount(int count) {
        AppSettings a = AppSettings.load(this);
        a.doorCount = count;
        a.save(this);
        showDoorCount(count);
    }

    /** With one door there is no second door and nothing needs its id. */
    private void showDoorCount(int count) {
        paintOption(oneDoor, count == 1);
        paintOption(twoDoors, count == 2);
        doorBox[1].setVisibility(count == 2 ? View.VISIBLE : View.GONE);
        pairBox[0].setVisibility(count == 2 ? View.VISIBLE : View.GONE);
        doorName[0].setHint(count == 1 ? R.string.door : R.string.outer_door);
        doorName[1].setHint(R.string.inner_door);
    }

    private void highlightSide(String side) {
        boolean d = side.equals("right");
        paintOption(left, !d);
        paintOption(right, d);
    }

    private void paintOption(Button b, boolean chosen) {
        b.setSelected(chosen);
        b.getBackground().setTint(chosen ? Ui.colors.text : Ui.colors.neutral);
        b.setTextColor(chosen ? Ui.colors.onText : Ui.colors.text);
    }

    private void chooseLanguage() {
        String[] names = new String[Rules.LANGUAGES.length + 1];
        names[0] = getString(R.string.car_language);
        System.arraycopy(Texts.NAMES, 0, names, 1, Texts.NAMES.length);
        int checked = 0;
        for (int i = 0; i < Rules.LANGUAGES.length; i++) {
            if (Rules.LANGUAGES[i].equals(AppSettings.load(this).language)) checked = i + 1;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.language_label)
                .setSingleChoiceItems(names, checked, (d, which) -> {
                    d.dismiss();
                    AppSettings a = AppSettings.load(this);
                    a.language = which == 0 ? "" : Rules.LANGUAGES[which - 1];
                    a.save(this);
                    recreate();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** The address and how to get in; a typed token replaces the login. */
    private AppSettings readConnection() {
        AppSettings a = AppSettings.load(this);
        a.changeUrl(Rules.url(url.getText().toString()));
        String typed = token.getText().toString().trim();
        if (!typed.isEmpty()) {
            a.token = Rules.token(typed);
            a.refreshToken = "";
        }
        if (!a.complete()) throw new Rules.Invalid(Rules.Field.LOGIN, "");
        return a;
    }

    /** Reads the fields; throws Rules.Invalid if any of them is wrong. */
    private AppSettings readFields() {
        AppSettings a = readConnection();
        a.openAll = Rules.action(open.getText().toString());
        a.closeAll = Rules.action(close.getText().toString());
        for (int i = 0; i < a.doorCount; i++) {
            a.doorName[i] = Rules.doorName(doorName[i].getText().toString());
            a.doorState[i] = Rules.entity(doorState[i].getText().toString());
            if (a.doorCount == 2) {
                a.doorId[i] = Rules.doorId(doorId[i].getText().toString());
                a.doorOpen[i] = Rules.optionalAction(doorOpen[i].getText().toString());
                a.doorClose[i] = Rules.optionalAction(doorClose[i].getText().toString());
            }
        }
        Rules.distinctDoors(a.doorCount, a.doorId[0], a.doorId[1]);
        Rules.doorActions(a.doorCount, a.openAll, a.closeAll, a.doorOpen, a.doorClose);
        a.homeWifi = wifi.getText().toString().trim();
        a.maxDistance = Rules.maxDistance(distance.getText().toString());
        return a;
    }

    /** As the Save button: goes to the tab of whatever is wrong. */
    private void saveAndShow() {
        try {
            readFields();
        } catch (Rules.Invalid e) {
            showTab(Rules.tab(e.field));
        }
        save();
    }

    private boolean save() {
        try {
            AppSettings a = readFields();
            a.save(this);
            show(a);
            say(getString(R.string.saved), Ui.colors.okText);
            return true;
        } catch (Rules.Invalid e) {
            say(Texts.invalid(this, e), Ui.colors.errorText);
            return false;
        }
    }

    private void addWifi() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.ACCESS_FINE_LOCATION}, REQUEST_LOCATION);
            return;
        }
        String current = Wifi.current(this);
        if (current == null) {
            say(getString(R.string.no_wifi_visible), Ui.colors.errorText);
            return;
        }
        wifi.setText(Rules.addWifi(wifi.getText().toString(), current));
        if (save()) say(getString(R.string.wifi_saved, current), Ui.colors.okText);
    }

    /** Read only: checks address, login or token, actions and states without moving anything. */
    private void testConnection() {
        AppSettings a;
        try {
            a = readFields();
        } catch (Rules.Invalid e) {
            showTab(Rules.tab(e.field));
            say(Texts.invalid(this, e), Ui.colors.errorText);
            return;
        }
        say(getString(R.string.testing), Ui.colors.muted);
        new Thread(() -> {
            HaClient ha = a.client();
            HaClient.Response failure = null;
            String failedEntity = null;
            List<String> entities = new ArrayList<>();
            entities.add(a.openAll);
            entities.add(a.closeAll);
            for (int i = 0; i < a.doorCount; i++) {
                entities.add(a.doorState[i]);
                if (a.doorCount == 2 && !a.doorOpen[i].isEmpty()) entities.add(a.doorOpen[i]);
                if (a.doorCount == 2 && !a.doorClose[i].isEmpty()) entities.add(a.doorClose[i]);
            }
            for (String e : entities) {
                HaClient.Response r = ha.status(e);
                if (!r.ok()) {
                    failure = r;
                    failedEntity = e;
                    break;
                }
            }
            HaClient.Response r = failure;
            String entity = failedEntity;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (r == null) say(getString(R.string.connection_ok), Ui.colors.okText);
                else if (r.status == HaClient.Status.NOT_FOUND) {
                    say(getString(R.string.not_found, entity), Ui.colors.errorText);
                } else say(Texts.message(this, r), Ui.colors.errorText);
            });
        }).start();
    }

    // --- Import ---

    private void importJson() {
        if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.READ_EXTERNAL_STORAGE}, REQUEST_STORAGE);
            return;
        }
        findFile();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        // If denied there is still the file picker, which needs no permission.
        if (code == REQUEST_STORAGE && results.length > 0) findFile();
        if (code == REQUEST_LOCATION && results.length > 0) {
            if (results[0] == PackageManager.PERMISSION_GRANTED) addWifi();
            else say(getString(R.string.no_location_permission), Ui.colors.errorText);
        }
    }

    private void findFile() {
        // The current name anywhere wins over the old one, which may be a leftover.
        for (String name : FILE_NAMES) {
            for (File folder : folders()) {
                File f = new File(folder, name);
                if (f.isFile() && f.canRead()) {
                    try (InputStream in = new FileInputStream(f)) {
                        apply(in);
                    } catch (IOException e) {
                        say(getString(R.string.cannot_read, f.toString()), Ui.colors.errorText);
                    }
                    return;
                }
            }
        }
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try {
            startActivityForResult(i, PICK_FILE);
        } catch (ActivityNotFoundException e) {
            say(getString(R.string.file_not_found, FILE_NAME), Ui.colors.errorText);
        }
    }

    private static List<File> folders() {
        List<File> l = new ArrayList<>();
        l.add(Environment.getExternalStorageDirectory());
        l.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS));
        // USB drives show up in different places depending on the maker.
        for (String parent : new String[] {"/storage", "/mnt/media_rw", "/mnt", "/mnt/usb"}) {
            File[] children = new File(parent).listFiles(File::isDirectory);
            if (children != null) for (File h : children) l.add(h);
        }
        return l;
    }

    @Override
    protected void onActivityResult(int code, int result, Intent picked) {
        if (code == LOGIN) {
            if (result == RESULT_OK) {
                // Only the connection fields: whatever else was being typed stays.
                AppSettings a = AppSettings.load(this);
                url.setText(a.url);
                showConnection(a);
                say(getString(R.string.logged_in), Ui.colors.okText);
            } else if (result == LoginActivity.RESULT_FAILED) {
                say(getString(R.string.login_failed), Ui.colors.errorText);
            }
            return;
        }
        if (code != PICK_FILE || result != RESULT_OK || picked == null || picked.getData() == null) return;
        try (InputStream in = getContentResolver().openInputStream(picked.getData())) {
            apply(in);
        } catch (IOException | SecurityException e) {
            say(getString(R.string.cannot_read_chosen), Ui.colors.errorText);
        }
    }

    private void apply(InputStream in) throws IOException {
        if (in == null) throw new IOException("empty");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        int n;
        while ((n = in.read(b)) > 0) {
            out.write(b, 0, n);
            if (out.size() > MAX_FILE_SIZE) {
                say(getString(R.string.not_json, FILE_NAME), Ui.colors.errorText);
                return;
            }
        }
        try {
            AppSettings a = AppSettings.load(this);
            a.importJson(new String(out.toByteArray(), StandardCharsets.UTF_8));
            a.save(this);
            show(a);
            say(getString(R.string.imported, FILE_NAME), Ui.colors.okText);
        } catch (Rules.Invalid e) {
            say(Texts.invalid(this, e), Ui.colors.errorText);
        }
    }

    private void say(String text, int color) {
        status.setText(text);
        status.setTextColor(color);
    }
}
