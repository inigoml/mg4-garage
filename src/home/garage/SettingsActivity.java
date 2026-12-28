package home.garage;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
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
 * Connection, scripts, entities, Wi-Fi, distance, button side and language; typed in or imported from garage.json.
 */
public final class SettingsActivity extends Activity {
    private static final String FILE_NAME = "garage.json";
    /** Also read: the name version 1.1 asked for. */
    private static final String[] FILE_NAMES = {FILE_NAME, "garaje.json"};
    private static final int REQUEST_STORAGE = 1;
    private static final int PICK_FILE = 2;
    private static final int REQUEST_LOCATION = 3;
    private static final int MAX_FILE_SIZE = 16_384;

    private EditText url, token, open, close, outer, inner, wifi, distance;
    private Button left, right;
    private TextView status;
    /** So that Android keeps what was typed when the language changes. */
    private int nextId = 1000;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Texts.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        int m = Ui.dp(this, 20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(m, m / 2, m, m / 2);

        LinearLayout actions = new LinearLayout(this);
        action(actions, R.string.back, Ui.NEUTRAL, this::finish);
        action(actions, R.string.import_json, Ui.NEUTRAL, this::importJson);
        action(actions, R.string.test_connection, Ui.NEUTRAL, this::testConnection);
        action(actions, R.string.save, Ui.WHITE, this::save);
        root.addView(actions);

        status = Ui.text(this, "", 20, Ui.GRAY);
        status.setPadding(0, m / 2, 0, m / 2);
        root.addView(status);

        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);

        fields.addView(Ui.text(this, getString(R.string.side_label), 16, Ui.GRAY));
        LinearLayout sides = new LinearLayout(this);
        left = action(sides, R.string.left, Ui.NEUTRAL, () -> chooseSide("left"));
        right = action(sides, R.string.right, Ui.NEUTRAL, () -> chooseSide("right"));
        addSpaced(fields, sides, m);

        fields.addView(Ui.text(this, getString(R.string.language_label), 16, Ui.GRAY));
        AppSettings current = AppSettings.load(this);
        String choice = getString(R.string.car_language);
        for (int i = 0; i < Rules.LANGUAGES.length; i++) {
            if (Rules.LANGUAGES[i].equals(current.language)) choice = Texts.NAMES[i];
        }
        addSpaced(fields, Ui.button(this, choice + "  ▾", Ui.NEUTRAL, 18, v -> chooseLanguage()), m);

        int text = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        url = field(fields, R.string.url_label, text | InputType.TYPE_TEXT_VARIATION_URI);
        token = field(fields, R.string.token_label, text | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        open = field(fields, R.string.script_open_label, text);
        close = field(fields, R.string.script_close_label, text);
        outer = field(fields, R.string.outer_state_label, text);
        inner = field(fields, R.string.inner_state_label, text);
        wifi = field(fields, R.string.wifi_label, text);
        addSpaced(fields, Ui.button(this, getString(R.string.add_wifi), Ui.NEUTRAL, 18,
                v -> addWifi()), m);
        distance = field(fields, R.string.distance_label, InputType.TYPE_CLASS_NUMBER);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(fields);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        show(current);
    }

    private void addSpaced(LinearLayout fields, View v, int m) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.topMargin = m / 4;
        p.bottomMargin = m;
        fields.addView(v, p);
    }

    private Button action(LinearLayout row, int name, int color, Runnable onRun) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.rightMargin = Ui.dp(this, 12);
        Button b = Ui.button(this, getString(name), color, 18, v -> onRun.run());
        row.addView(b, p);
        return b;
    }

    private EditText field(LinearLayout fields, int name, int type) {
        fields.addView(Ui.text(this, getString(name), 16, Ui.GRAY));
        EditText e = new EditText(this);
        e.setId(nextId++);
        e.setInputType(type);
        e.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_DONE);
        e.setSingleLine(true);
        e.setTextSize(20);
        e.setGravity(Gravity.CENTER_VERTICAL);
        e.setTextColor(Ui.WHITE);
        e.setHintTextColor(Ui.GRAY);
        fields.addView(e, new LinearLayout.LayoutParams(-1, -2));
        return e;
    }

    private void show(AppSettings a) {
        url.setText(a.url);
        // The saved token is never shown again.
        token.setText("");
        token.setHint(a.token.isEmpty() ? R.string.token_unset : R.string.token_saved);
        open.setText(a.scriptOpen);
        close.setText(a.scriptClose);
        outer.setText(a.outerState);
        inner.setText(a.innerState);
        wifi.setText(a.homeWifi);
        distance.setText(String.valueOf(a.maxDistance));
        highlightSide(a.buttonSide);
    }

    /** Side and language are saved as soon as they are chosen, without pressing Save. */
    private void chooseSide(String side) {
        AppSettings a = AppSettings.load(this);
        a.buttonSide = side;
        a.save(this);
        highlightSide(side);
    }

    private void highlightSide(String side) {
        boolean d = side.equals("right");
        paintOption(left, !d);
        paintOption(right, d);
    }

    private void paintOption(Button b, boolean chosen) {
        b.setSelected(chosen);
        b.getBackground().setTint(chosen ? Ui.WHITE : Ui.NEUTRAL);
        b.setTextColor(chosen ? Ui.DARK : Ui.WHITE);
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

    /** Reads the fields; throws Rules.Invalid if any of them is wrong. */
    private AppSettings readFields() {
        AppSettings a = AppSettings.load(this);
        a.url = Rules.url(url.getText().toString());
        String newValue = token.getText().toString();
        a.token = Rules.token(newValue.trim().isEmpty() ? a.token : newValue);
        a.scriptOpen = Rules.script(open.getText().toString());
        a.scriptClose = Rules.script(close.getText().toString());
        a.outerState = Rules.entity(outer.getText().toString());
        a.innerState = Rules.entity(inner.getText().toString());
        a.homeWifi = wifi.getText().toString().trim();
        a.maxDistance = Rules.maxDistance(distance.getText().toString());
        return a;
    }

    private boolean save() {
        try {
            AppSettings a = readFields();
            a.save(this);
            show(a);
            say(getString(R.string.saved), Ui.OK_TEXT);
            return true;
        } catch (Rules.Invalid e) {
            say(Texts.invalid(this, e), Ui.ERROR_TEXT);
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
            say(getString(R.string.no_wifi_visible), Ui.ERROR_TEXT);
            return;
        }
        wifi.setText(Rules.addWifi(wifi.getText().toString(), current));
        if (save()) say(getString(R.string.wifi_saved, current), Ui.OK_TEXT);
    }

    /** Read only: checks address, token, scripts and states without moving anything. */
    private void testConnection() {
        AppSettings a;
        try {
            a = readFields();
        } catch (Rules.Invalid e) {
            say(Texts.invalid(this, e), Ui.ERROR_TEXT);
            return;
        }
        say(getString(R.string.testing), Ui.GRAY);
        new Thread(() -> {
            HaClient ha = new HaClient(a.url, a.token);
            HaClient.Response failure = null;
            String failedEntity = null;
            for (String e : new String[] {"script." + a.scriptOpen, "script." + a.scriptClose,
                    a.outerState, a.innerState}) {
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
                if (r == null) say(getString(R.string.connection_ok), Ui.OK_TEXT);
                else if (r.status == HaClient.Status.NOT_FOUND) {
                    say(getString(R.string.not_found, entity), Ui.ERROR_TEXT);
                } else say(Texts.message(this, r), Ui.ERROR_TEXT);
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
            else say(getString(R.string.no_location_permission), Ui.ERROR_TEXT);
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
                        say(getString(R.string.cannot_read, f.toString()), Ui.ERROR_TEXT);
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
            say(getString(R.string.file_not_found, FILE_NAME), Ui.ERROR_TEXT);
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
        if (code != PICK_FILE || result != RESULT_OK || picked == null || picked.getData() == null) return;
        try (InputStream in = getContentResolver().openInputStream(picked.getData())) {
            apply(in);
        } catch (IOException | SecurityException e) {
            say(getString(R.string.cannot_read_chosen), Ui.ERROR_TEXT);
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
                say(getString(R.string.not_json, FILE_NAME), Ui.ERROR_TEXT);
                return;
            }
        }
        try {
            AppSettings a = AppSettings.load(this);
            a.importJson(new String(out.toByteArray(), StandardCharsets.UTF_8));
            a.save(this);
            show(a);
            say(getString(R.string.imported, FILE_NAME), Ui.OK_TEXT);
        } catch (Rules.Invalid e) {
            say(Texts.invalid(this, e), Ui.ERROR_TEXT);
        }
    }

    private void say(String text, int color) {
        status.setText(text);
        status.setTextColor(color);
    }
}
