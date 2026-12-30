package io.github.inigoml.mg4garage;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import org.json.JSONException;
import org.json.JSONObject;

/** Settings kept in the app's private storage. */
final class AppSettings {
    private static final String STORE = "settings";

    String url = "";
    /** Long-lived token; empty when a user has logged in. */
    String token = "";
    /** Login of a user; empty when a long-lived token is used. */
    String refreshToken = "";
    /** What runs to open and close every door: a script or a cover. */
    String openAll = "script.garaje_abrir";
    String closeAll = "script.garaje_cerrar";
    /** A door's own script or cover; empty = the main one, with the door id. */
    final String[] doorOpen = {"", ""};
    final String[] doorClose = {"", ""};
    /** 1 or 2. With one there is no "door by door" screen. */
    int doorCount = 2;
    final String[] doorId = {Rules.DEFAULT_ID_1, Rules.DEFAULT_ID_2};
    /** Empty = the translated name. */
    final String[] doorName = {"", ""};
    final String[] doorState = {"input_select.garaje_exterior_estado", "input_select.garaje_interior_estado"};
    /** Network names separated by commas; empty = Wi-Fi is not used. */
    String homeWifi = "";
    int maxDistance = Rules.DEFAULT_DISTANCE_M;
    /** Side of the main screen where Open and Close go. */
    String buttonSide = "left";
    /** "dark", "light" or "auto". */
    String theme = "dark";
    /** Window mode, a preview. */
    boolean windowed;
    /** Empty = the car's language. */
    String language = "";

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(STORE, Context.MODE_PRIVATE);
    }

    static AppSettings load(Context c) {
        SharedPreferences p = prefs(c);
        AppSettings a = new AppSettings();
        a.url = p.getString("url", a.url);
        a.token = p.getString("token", a.token);
        a.refreshToken = p.getString("refresh_token", a.refreshToken);
        a.openAll = p.getString("script_open", a.openAll);
        a.closeAll = p.getString("script_close", a.closeAll);
        a.doorCount = p.getInt("doors", a.doorCount);
        for (int i = 0; i < 2; i++) {
            String key = "door" + (i + 1) + "_";
            a.doorId[i] = p.getString(key + "id", a.doorId[i]);
            a.doorName[i] = p.getString(key + "name", a.doorName[i]);
            a.doorState[i] = p.getString(key + "state", a.doorState[i]);
            a.doorOpen[i] = p.getString(key + "open", a.doorOpen[i]);
            a.doorClose[i] = p.getString(key + "close", a.doorClose[i]);
        }
        a.homeWifi = p.getString("home_wifi", a.homeWifi);
        a.maxDistance = p.getInt("max_distance_m", a.maxDistance);
        a.buttonSide = Rules.side(p.getString("button_side", a.buttonSide));
        a.theme = Rules.theme(p.getString("theme", a.theme));
        a.windowed = p.getBoolean("windowed", false);
        a.language = p.getString("language", a.language);
        return a;
    }

    boolean complete() { return !url.isEmpty() && (!token.isEmpty() || !refreshToken.isEmpty()); }

    HaClient client(int connectMs, int readMs) {
        return refreshToken.isEmpty() ? new HaClient(url, token, connectMs, readMs)
                : HaClient.login(url, refreshToken, connectMs, readMs);
    }

    /** For commands: waits long enough for Home Assistant to answer. */
    HaClient client() { return client(8_000, 15_000); }

    /** A login belongs to one server: it is never sent to another address. */
    void changeUrl(String newUrl) {
        if (!newUrl.equals(url)) refreshToken = "";
        url = newUrl;
    }

    void save(Context c) {
        SharedPreferences.Editor e = prefs(c).edit();
        for (int i = 0; i < 2; i++) {
            String key = "door" + (i + 1) + "_";
            e.putString(key + "id", doorId[i]);
            e.putString(key + "name", doorName[i]);
            e.putString(key + "state", doorState[i]);
            e.putString(key + "open", doorOpen[i]);
            e.putString(key + "close", doorClose[i]);
        }
        e.putInt("doors", doorCount)
                .putString("url", url)
                .putString("token", token)
                .putString("refresh_token", refreshToken)
                .putString("script_open", openAll)
                .putString("script_close", closeAll)
                .putString("home_wifi", homeWifi)
                .putInt("max_distance_m", maxDistance)
                .putString("button_side", buttonSide)
                .putString("theme", theme)
                .putBoolean("windowed", windowed)
                .putString("language", language)
                .apply();
    }

    /** Reads garage.json (or a garaje.json from version 1.1); what the file lacks stays as it was. */
    void importJson(String text) {
        JSONObject j;
        try {
            j = new JSONObject(text.startsWith("\uFEFF") ? text.substring(1) : text);
        } catch (JSONException e) {
            throw new Rules.Invalid(Rules.Field.JSON, "");
        }
        // Everything is validated first, so that an import is never left half done.
        String newUrl = Rules.url(value(j, "url", url));
        String fileToken = value(j, "token", "");
        // Without a token in the file the login, if any, stays.
        boolean keepLogin = fileToken.isEmpty() && !refreshToken.isEmpty() && newUrl.equals(url);
        String newToken = keepLogin ? "" : Rules.token(fileToken.isEmpty() ? token : fileToken);
        String open = Rules.action(value(j, "script_open", openAll));
        String close = Rules.action(value(j, "script_close", closeAll));
        int count = Rules.doorCount(value(j, "doors", "" + doorCount));
        String[] ids = new String[2];
        String[] names = new String[2];
        String[] states = new String[2];
        String[] opens = new String[2];
        String[] closes = new String[2];
        for (int i = 0; i < 2; i++) {
            String key = "door" + (i + 1) + "_";
            ids[i] = Rules.doorId(value(j, key + "id", doorId[i]));
            names[i] = Rules.doorName(value(j, key + "name", doorName[i]));
            states[i] = Rules.entity(value(j, key + "state", doorState[i]));
            opens[i] = Rules.optionalAction(value(j, key + "open", doorOpen[i]));
            closes[i] = Rules.optionalAction(value(j, key + "close", doorClose[i]));
        }
        Rules.distinctDoors(count, ids[0], ids[1]);
        Rules.doorActions(count, open, close, opens, closes);
        String wifi = value(j, "home_wifi", homeWifi).trim();
        int distance = Rules.maxDistance(value(j, "max_distance_m", "" + maxDistance));
        String side = Rules.side(value(j, "button_side", buttonSide));
        changeUrl(newUrl);
        token = newToken;
        if (!keepLogin) refreshToken = "";
        openAll = open;
        closeAll = close;
        System.arraycopy(opens, 0, doorOpen, 0, 2);
        System.arraycopy(closes, 0, doorClose, 0, 2);
        doorCount = count;
        System.arraycopy(ids, 0, doorId, 0, 2);
        System.arraycopy(names, 0, doorName, 0, 2);
        System.arraycopy(states, 0, doorState, 0, 2);
        homeWifi = wifi;
        maxDistance = distance;
        buttonSide = side;
    }

    private static String value(JSONObject j, String key, String fallback) {
        return j.optString(key, j.optString(Rules.legacyName(key), fallback));
    }

    /** Last position seen by the app: there is usually no GPS inside the garage. */
    static void savePosition(Context c, Location l) {
        prefs(c).edit()
                .putString("pos_lat", "" + l.getLatitude())
                .putString("pos_lon", "" + l.getLongitude())
                .putLong("pos_time", System.currentTimeMillis())
                .apply();
    }

    static Location lastPosition(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.contains("pos_lat")) return null;
        Location l = new Location("saved");
        l.setLatitude(Double.parseDouble(p.getString("pos_lat", "0")));
        l.setLongitude(Double.parseDouble(p.getString("pos_lon", "0")));
        l.setTime(p.getLong("pos_time", 0));
        return l;
    }
}
