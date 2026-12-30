package io.github.inigoml.mg4garage;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * State of both doors and the commands: both at once on the main screen, one at a time on "Door by door".
 * Opening needs the home Wi-Fi or a nearby GPS position; closing always works.
 */
public class MainActivity extends Activity implements LocationListener {
    private static final long GPS_WAIT_MS = 8_000;
    private static final long POLL_INTERVAL_MS = 2_000;
    private static final int REQUEST_LOCATION = 1;
    /** Stands for every door, where one is named by its position. */
    private static final int ALL = -1;

    /** Link with Home Assistant, according to the last state poll. */
    private enum Link { CONNECTING, CONNECTED, NO_CONNECTION, TOKEN_REJECTED }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    /** Separate from the command one: a slow poll must not delay a command. */
    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    private LocationManager gps;
    private Location lastLocation;
    /** Home coordinates while an opening waits for a position; null when none is waiting. */
    private double[] pendingHome;
    /** Door of that waiting opening, or ALL. */
    private int pendingDoor;
    /** Changes when leaving the screen: a half-done opening must not finish in the background. */
    private int generation;
    /** Changes when the polls in flight stop being valid. */
    private int pollGeneration;
    private boolean visible;
    private AlertDialog dialog;
    private final Runnable waitTimeout = () -> resolve(true);
    private final Runnable poll = this::poll;

    // What is on screen. Kept here so the screen can be rebuilt without losing it.
    private boolean onDoors;
    private boolean busy;
    private final Rules.DoorState[] doorStates = {Rules.DoorState.NO_DATA, Rules.DoorState.NO_DATA};
    private Link link = Link.CONNECTING;
    /** Polls in a row refused for the login or token. */
    private int refusals;
    private String statusText = "";
    /** Theme the screen was built with. */
    private boolean dark;
    private int statusColor;

    private final List<View> commandButtons = new ArrayList<>();
    /** Doors on screen, as set up when it was built. */
    private int doorCount = 2;
    private final DoorView[] doorViews = new DoorView[2];
    private final TextView[] labels = new TextView[2];
    private TextView status;
    private TextView linkLabel;
    private View dot;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Texts.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        setTheme(Ui.applyTheme(this, isWindow()));
        dark = Ui.wantsDark(this);
        statusColor = Ui.colors.muted;
        super.onCreate(b);
        if (changeMode()) return;
        gps = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (b != null) onDoors = b.getBoolean("on_doors");
        build();
        if (AppSettings.load(this).maxDistance > 0 && !hasPermission()) requestLocation();
    }

    /** WindowActivity is the same screens in a window. */
    boolean isWindow() { return false; }

    /** Called when the views are in place. */
    void onBuilt() {}

    /** Full screen and window are two activities: moves to the other one if the setting asks for it. */
    private boolean changeMode() {
        if (AppSettings.load(this).windowed == isWindow()) return false;
        startActivity(new Intent(this, isWindow() ? MainActivity.class : WindowActivity.class));
        finish();
        overridePendingTransition(0, 0);
        return true;
    }

    /** The car switched between day and night. */
    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (Ui.wantsDark(this) != dark) recreate();
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putBoolean("on_doors", onDoors);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // The window mode, the theme or the language may have changed in Settings.
        if (changeMode()) return;
        if (Ui.wantsDark(this) != dark) {
            recreate();
            return;
        }
        String language = Texts.language(Texts.wrap(getApplicationContext())).getLanguage();
        if (!language.equals(Texts.language(this).getLanguage())) {
            recreate();
            return;
        }
        visible = true;
        busy = false;
        boolean complete = AppSettings.load(this).complete();
        statusText = getString(complete ? R.string.choose_action : R.string.not_configured);
        statusColor = complete ? Ui.colors.muted : Ui.colors.errorText;
        forgetState();
        build();
        listenToGps();
        refresh();
    }

    @Override
    protected void onPause() {
        super.onPause();
        visible = false;
        generation++;
        pollGeneration++;
        pendingHome = null;
        handler.removeCallbacks(waitTimeout);
        handler.removeCallbacks(poll);
        if (dialog != null) dialog.dismiss();
        gps.removeUpdates(this);
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Coming back to the app starts on the main screen.
        if (!isChangingConfigurations()) onDoors = false;
    }

    @Override
    protected void onDestroy() {
        network.shutdown();
        reader.shutdown();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (onDoors) showDoors(false);
        else super.onBackPressed();
    }

    // --- Door state ---

    private void forgetState() {
        doorStates[0] = Rules.DoorState.NO_DATA;
        doorStates[1] = Rules.DoorState.NO_DATA;
        link = Link.CONNECTING;
        refusals = 0;
    }

    /** Polls now, dropping whatever was in progress. */
    private void refresh() {
        pollGeneration++;
        handler.removeCallbacks(poll);
        if (visible) poll();
    }

    private void poll() {
        AppSettings a = AppSettings.load(this);
        if (!a.complete()) return;
        int mine = pollGeneration;
        reader.execute(() -> {
            if (mine != pollGeneration) return;
            HaClient ha = a.client(5_000, 5_000);
            HaClient.Response first = ha.status(a.doorState[0]);
            HaClient.Response last = first;
            Rules.DoorState[] read = {readDoor(first), Rules.DoorState.NO_DATA};
            if (a.doorCount == 2) {
                // With no connection there is no point waiting again for the second door.
                if (answered(first)) last = ha.status(a.doorState[1]);
                read[1] = readDoor(last);
            }
            Link newValue = linkFor(last);
            runOnUiThread(() -> {
                if (mine != pollGeneration) return;
                doorStates[0] = read[0];
                doorStates[1] = read[1];
                link = newValue;
                refusals = newValue == Link.TOKEN_REJECTED ? refusals + 1 : 0;
                render();
                handler.removeCallbacks(poll);
                if (Rules.keepPolling(refusals)) handler.postDelayed(poll, POLL_INTERVAL_MS);
            });
        });
    }

    private static boolean answered(HaClient.Response r) {
        return r.status == HaClient.Status.OK || r.status == HaClient.Status.NOT_FOUND;
    }

    private static Link linkFor(HaClient.Response r) {
        if (answered(r)) return Link.CONNECTED;
        return r.status == HaClient.Status.TOKEN ? Link.TOKEN_REJECTED : Link.NO_CONNECTION;
    }

    private static Rules.DoorState readDoor(HaClient.Response r) {
        if (!r.ok()) return Rules.DoorState.NO_DATA;
        try {
            return Rules.doorState(new JSONObject(r.body).getString("state"));
        } catch (JSONException e) {
            return Rules.DoorState.NO_DATA;
        }
    }

    // --- Commands ---

    private void pressClose(int door) {
        AppSettings a = AppSettings.load(this);
        if (settingsMissing(a)) return;
        send(a, false, door);
    }

    private void pressOpen(int door) {
        AppSettings a = AppSettings.load(this);
        if (settingsMissing(a)) return;
        if (a.maxDistance == 0 || onHomeWifi(this, a)) {
            send(a, true, door);
            return;
        }
        pendingDoor = door;
        busy(true);
        say(getString(R.string.checking_distance), Ui.colors.muted);
        int mine = generation;
        network.execute(() -> {
            HaClient.Response r = a.client().status("zone.home");
            double[] home = r.ok() ? coordinates(r.body) : null;
            runOnUiThread(() -> {
                if (mine != generation) return;
                if (home == null) {
                    busy(false);
                    say(r.ok() || r.status == HaClient.Status.NOT_FOUND
                            ? getString(R.string.no_home_location)
                            : Texts.message(this, r), Ui.colors.errorText);
                    return;
                }
                pendingHome = home;
                if (hasPermission()) {
                    handler.postDelayed(waitTimeout, GPS_WAIT_MS);
                    resolve(false);
                } else {
                    resolve(true); // without permission no position is going to arrive
                }
            });
        });
    }

    private static double[] coordinates(String json) {
        try {
            JSONObject at = new JSONObject(json).getJSONObject("attributes");
            return new double[] {at.getDouble("latitude"), at.getDouble("longitude")};
        } catch (JSONException e) {
            return null;
        }
    }

    /** Decides whether to open. Without a fresh position it waits for the GPS until time runs out. */
    private void resolve(boolean timedOut) {
        if (pendingHome == null) return;
        Location l = bestPosition();
        boolean current = l != null && isFresh(l);
        if (!current && !timedOut) {
            say(getString(R.string.finding_position), Ui.colors.muted);
            return;
        }
        handler.removeCallbacks(waitTimeout);
        double[] home = pendingHome;
        pendingHome = null;
        int door = pendingDoor;
        busy(false);

        AppSettings a = AppSettings.load(this);
        Double d = l == null ? null
                : Rules.distanceM(l.getLatitude(), l.getLongitude(), home[0], home[1]);
        switch (Rules.decide(onHomeWifi(this, a), d, current, a.maxDistance)) {
            case OPEN:
                send(a, true, door);
                break;
            case TOO_FAR:
                say(getString(R.string.too_far, metres(d), metres(a.maxDistance)), Ui.colors.errorText);
                break;
            default:
                confirm(a, door, l, d);
        }
    }

    private String metres(double m) {
        return Rules.metres(m, Texts.language(this));
    }

    private static boolean onHomeWifi(Context c, AppSettings a) {
        return !a.homeWifi.isEmpty() && Rules.isHomeWifi(Wifi.current(c), a.homeWifi);
    }

    /** l and d are null if the car has never reported its position. */
    private void confirm(AppSettings a, int door, Location l, Double d) {
        String detail = getString(R.string.no_previous_position);
        if (l != null && d != null) {
            String when = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT,
                    Texts.language(this)).format(new Date(time(l)));
            detail = getString(R.string.last_position, metres(d), when);
        }
        String question = door == ALL ? getString(R.string.ask_open)
                : getString(R.string.ask_open_door, doorName(a, door));
        say(getString(R.string.no_gps_now), Ui.colors.muted);
        String no = getString(R.string.not_opened);
        dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.no_gps_title)
                .setMessage(detail + "\n\n" + question)
                .setPositiveButton(R.string.open, (x, y) -> send(a, true, door))
                .setNegativeButton(R.string.cancel, (x, y) -> say(no, Ui.colors.muted))
                .setOnCancelListener(x -> say(no, Ui.colors.muted))
                .show();
    }

    private void send(AppSettings a, boolean opens, int door) {
        String name = getString(opens ? R.string.open : R.string.close)
                + (door == ALL ? "" : " · " + doorName(a, door));
        String all = opens ? a.openAll : a.closeAll;
        String[] command = door == ALL ? new String[] {all, null}
                : Rules.command(all, opens ? a.doorOpen[door] : a.doorClose[door], a.doorId[door]);
        busy(true);
        say(getString(R.string.sending, name), Ui.colors.muted);
        network.execute(() -> {
            HaClient.Response r = a.client().run(command[0], opens, command[1]);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                busy(false);
                if (r.ok()) say(getString(R.string.sent, name), Ui.colors.okText);
                else say(Texts.message(this, r), Ui.colors.errorText);
                refresh();
            });
        });
    }

    private String doorName(AppSettings a, int door) {
        if (!a.doorName[door].isEmpty()) return a.doorName[door];
        if (a.doorCount == 1) return getString(R.string.door);
        return getString(door == 0 ? R.string.outer_door : R.string.inner_door);
    }

    // --- Position ---

    private boolean hasPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestLocation() {
        requestPermissions(new String[] {Manifest.permission.ACCESS_FINE_LOCATION}, REQUEST_LOCATION);
    }

    private void listenToGps() {
        if (!hasPermission() || AppSettings.load(this).maxDistance == 0) return;
        for (String p : gps.getAllProviders()) {
            if (p.equals(LocationManager.PASSIVE_PROVIDER)) continue;
            try {
                gps.requestLocationUpdates(p, 1000, 0, this);
            } catch (RuntimeException e) {
                // A provider the car advertises but does not allow: try the others.
            }
        }
    }

    private Location bestPosition() {
        Location best = lastLocation;
        if (hasPermission()) {
            for (String p : gps.getAllProviders()) {
                try {
                    best = newest(best, gps.getLastKnownLocation(p));
                } catch (RuntimeException e) {
                    // Same as above.
                }
            }
        }
        return best != null ? best : AppSettings.lastPosition(this);
    }

    private static Location newest(Location a, Location b) {
        if (a == null) return b;
        if (b == null) return a;
        // A fresh, precise position beats a slightly newer but vague one (mobile network).
        if (isFresh(a) != isFresh(b)) return isFresh(a) ? a : b;
        return b.getElapsedRealtimeNanos() > a.getElapsedRealtimeNanos() ? b : a;
    }

    private static long ageMs(Location l) {
        return SystemClock.elapsedRealtime() - l.getElapsedRealtimeNanos() / 1_000_000;
    }

    /** Time by the system clock: the one the GPS brings may be shifted. */
    private static long time(Location l) {
        return l.getElapsedRealtimeNanos() == 0 ? l.getTime() : System.currentTimeMillis() - ageMs(l);
    }

    private static boolean isFresh(Location l) {
        if (l.getElapsedRealtimeNanos() == 0) return false; // saved in another session
        return Rules.isFresh(ageMs(l), l.hasAccuracy() ? l.getAccuracy() : 0);
    }

    @Override
    public void onLocationChanged(Location l) {
        lastLocation = newest(lastLocation, l);
        if (isFresh(l)) AppSettings.savePosition(this, l);
        resolve(false);
    }

    @Override public void onStatusChanged(String p, int s, Bundle b) {}
    @Override public void onProviderEnabled(String p) {}
    @Override public void onProviderDisabled(String p) {}

    // --- Screen ---

    private void showDoors(boolean on) {
        onDoors = on;
        build();
    }

    private void build() {
        commandButtons.clear();
        AppSettings settings = AppSettings.load(this);
        doorCount = settings.doorCount;
        if (doorCount == 1) onDoors = false;
        int m = Ui.dp(this, 16);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(m, m / 2, m, m / 2);

        root.addView(header(), new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams middle = new LinearLayout.LayoutParams(-1, 0, 1);
        middle.topMargin = m / 2;
        root.addView(onDoors ? doorsView(settings) : mainView(settings), middle);

        status = Ui.text(this, "", 20, Ui.colors.muted);
        status.setGravity(Gravity.CENTER);
        status.setMinLines(2);
        status.setMaxLines(2);
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        onBuilt();
        render();
    }

    private View header() {
        int m = Ui.dp(this, 12);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        if (onDoors) {
            Button back = Ui.button(this, "← " + getString(R.string.back), Ui.colors.neutral, 18,
                    v -> showDoors(false));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.rightMargin = m;
            row.addView(back, p);
        }
        TextView title = Ui.text(this,
                getString(onDoors ? R.string.door_by_door : R.string.app_name), 26, Ui.colors.text);
        title.setMaxLines(1);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));

        dot = new View(this);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(this, 10), Ui.dp(this, 10));
        p.rightMargin = m / 2;
        row.addView(dot, p);
        linkLabel = Ui.text(this, "", 16, Ui.colors.muted);
        LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(-2, -2);
        q.rightMargin = m;
        row.addView(linkLabel, q);
        row.addView(Ui.button(this, getString(R.string.settings), Ui.colors.neutral, 18,
                v -> startActivity(new Intent(this, SettingsActivity.class))));
        if (isWindow()) {
            Button exit = Ui.button(this, "✕", Ui.colors.neutral, 18, v -> finish());
            exit.setContentDescription(getString(R.string.close_window));
            LinearLayout.LayoutParams x = new LinearLayout.LayoutParams(Ui.dp(this, 56), -2);
            x.leftMargin = m;
            row.addView(exit, x);
        }
        return row;
    }

    private View mainView(AppSettings settings) {
        LinearLayout actions = Ui.card(this);
        LinearLayout both = new LinearLayout(this);
        String detail = doorCount == 2 ? getString(R.string.both_doors) : null;
        addHalf(both, command(Ui.action(this, true, getString(R.string.open), detail, 72, 40,
                v -> pressOpen(ALL))), 0);
        addHalf(both, command(Ui.action(this, false, getString(R.string.close), detail, 72, 40,
                v -> pressClose(ALL))), 1);
        actions.addView(both, new LinearLayout.LayoutParams(-1, 0, 1));
        if (doorCount == 2) {
            Button single = Ui.button(this, getString(R.string.door_by_door) + "  ›", Ui.colors.text, 22,
                    v -> showDoors(true));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = Ui.dp(this, 12);
            actions.addView(single, p);
        }

        LinearLayout doors = Ui.card(this);
        doors.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < doorCount; i++) {
            LinearLayout column = new LinearLayout(this);
            column.setOrientation(LinearLayout.VERTICAL);
            doorViews[i] = new DoorView(this);
            column.addView(doorViews[i], new LinearLayout.LayoutParams(-1, 0, 1));
            column.addView(Ui.autoSizeLabel(this, doorName(settings, i), 20, Ui.colors.muted),
                    new LinearLayout.LayoutParams(-1, Ui.dp(this, 32)));
            labels[i] = Ui.autoSizeLabel(this, "", 30, Ui.colors.text);
            column.addView(labels[i], new LinearLayout.LayoutParams(-1, Ui.dp(this, 48)));
            if (doorCount == 2) addHalf(doors, column, i);
            else doors.addView(column, new LinearLayout.LayoutParams(-1, -1));
        }

        LinearLayout row = new LinearLayout(this);
        boolean right = settings.buttonSide.equals("right");
        addHalf(row, right ? doors : actions, 0);
        addHalf(row, right ? actions : doors, 1);
        // Left and right are the car's sides, not the reading direction.
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        return row;
    }

    private View doorsView(AppSettings settings) {
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < 2; i++) {
            int door = i;
            LinearLayout card = Ui.card(this);
            LinearLayout title = new LinearLayout(this);
            title.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = Ui.autoSizeLabel(this, doorName(settings, door), 26, Ui.colors.text);
            name.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            title.addView(name, new LinearLayout.LayoutParams(0, -1, 1));
            labels[i] = Ui.autoSizeLabel(this, "", 26, Ui.colors.text);
            labels[i].setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            title.addView(labels[i], new LinearLayout.LayoutParams(0, -1, 1.4f));
            card.addView(title, new LinearLayout.LayoutParams(-1, Ui.dp(this, 44)));

            doorViews[i] = new DoorView(this);
            LinearLayout.LayoutParams d = new LinearLayout.LayoutParams(-1, 0, 1);
            d.topMargin = d.bottomMargin = Ui.dp(this, 8);
            card.addView(doorViews[i], d);

            LinearLayout buttons = new LinearLayout(this);
            addHalf(buttons, command(Ui.action(this, true, getString(R.string.open), null, 36, 26,
                    v -> pressOpen(door))), 0);
            addHalf(buttons, command(Ui.action(this, false, getString(R.string.close), null, 36, 26,
                    v -> pressClose(door))), 1);
            card.addView(buttons, new LinearLayout.LayoutParams(-1, Ui.dp(this, 110)));
            addHalf(row, card, i);
        }
        return row;
    }

    /** Adds one of the two halves of a row. */
    private void addHalf(LinearLayout row, View v, int side) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
        if (side == 0) p.rightMargin = Ui.dp(this, 6);
        else p.leftMargin = Ui.dp(this, 6);
        row.addView(v, p);
    }

    private View command(View button) {
        commandButtons.add(button);
        return button;
    }

    /** Puts what is in memory on the views. */
    private void render() {
        for (int i = 0; i < doorCount; i++) {
            doorViews[i].show(doorStates[i]);
            labels[i].setText(Texts.doorState(doorStates[i]));
            labels[i].setTextColor(doorStates[i] == Rules.DoorState.CLOSED ? Ui.colors.green
                    : doorStates[i] == Rules.DoorState.NO_DATA ? Ui.colors.muted : Ui.colors.amber);
        }
        for (View v : commandButtons) {
            v.setEnabled(!busy);
            v.setAlpha(busy ? 0.4f : 1f);
        }
        status.setText(statusText);
        status.setTextColor(statusColor);

        boolean complete = AppSettings.load(this).complete();
        dot.setVisibility(complete ? View.VISIBLE : View.GONE);
        linkLabel.setVisibility(complete ? View.VISIBLE : View.GONE);
        linkLabel.setText(link == Link.CONNECTED ? R.string.connected
                : link == Link.CONNECTING ? R.string.connecting
                : link == Link.TOKEN_REJECTED ? R.string.token_rejected : R.string.no_connection);
        dot.setBackground(Ui.box(this, link == Link.CONNECTED ? Ui.colors.green
                : link == Link.CONNECTING ? Ui.colors.muted : Ui.colors.errorText, 5));
    }

    private boolean settingsMissing(AppSettings a) {
        if (a.complete()) return false;
        startActivity(new Intent(this, SettingsActivity.class));
        return true;
    }

    private void busy(boolean on) {
        busy = on;
        render();
    }

    private void say(String text, int color) {
        statusText = text;
        statusColor = color;
        render();
    }
}
