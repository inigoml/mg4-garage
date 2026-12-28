package home.garage;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import java.util.Map;
import org.json.JSONException;
import org.json.JSONObject;

/** Settings kept in the app's private storage. */
final class AppSettings {
    private static final String STORE = "settings";
    private static final String LEGACY_STORE = "ajustes";

    String url = "";
    String token = "";
    String scriptOpen = "garaje_abrir";
    String scriptClose = "garaje_cerrar";
    String outerState = "input_select.garaje_exterior_estado";
    String innerState = "input_select.garaje_interior_estado";
    /** Network names separated by commas; empty = Wi-Fi is not used. */
    String homeWifi = "";
    int maxDistance = Rules.DEFAULT_DISTANCE_M;
    /** Side of the main screen where Open and Close go. */
    String buttonSide = "left";
    /** Empty = the car's language. */
    String language = "";

    private static SharedPreferences prefs(Context c) {
        SharedPreferences p = c.getSharedPreferences(STORE, Context.MODE_PRIVATE);
        if (p.getAll().isEmpty()) migrate(c, p);
        return p;
    }

    /** Moves what version 1.1 saved, so that updating keeps the token and the settings. */
    private static void migrate(Context c, SharedPreferences target) {
        SharedPreferences old = c.getSharedPreferences(LEGACY_STORE, Context.MODE_PRIVATE);
        Map<String, Object> moved = Rules.migrate(old.getAll());
        if (moved.isEmpty()) return;
        SharedPreferences.Editor e = target.edit();
        for (Map.Entry<String, Object> m : moved.entrySet()) {
            Object v = m.getValue();
            if (v instanceof Integer) e.putInt(m.getKey(), (Integer) v);
            else if (v instanceof Long) e.putLong(m.getKey(), (Long) v);
            else e.putString(m.getKey(), v.toString());
        }
        // The old copy holds the token: it goes only once the new one is on disk.
        if (e.commit()) old.edit().clear().apply();
    }

    static AppSettings load(Context c) {
        SharedPreferences p = prefs(c);
        AppSettings a = new AppSettings();
        a.url = p.getString("url", a.url);
        a.token = p.getString("token", a.token);
        a.scriptOpen = p.getString("script_open", a.scriptOpen);
        a.scriptClose = p.getString("script_close", a.scriptClose);
        a.outerState = p.getString("state_outer", a.outerState);
        a.innerState = p.getString("state_inner", a.innerState);
        a.homeWifi = p.getString("home_wifi", a.homeWifi);
        a.maxDistance = p.getInt("max_distance_m", a.maxDistance);
        a.buttonSide = Rules.side(p.getString("button_side", a.buttonSide));
        a.language = p.getString("language", a.language);
        return a;
    }

    boolean complete() { return !url.isEmpty() && !token.isEmpty(); }

    void save(Context c) {
        prefs(c).edit()
                .putString("url", url)
                .putString("token", token)
                .putString("script_open", scriptOpen)
                .putString("script_close", scriptClose)
                .putString("state_outer", outerState)
                .putString("state_inner", innerState)
                .putString("home_wifi", homeWifi)
                .putInt("max_distance_m", maxDistance)
                .putString("button_side", buttonSide)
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
        String newToken = Rules.token(value(j, "token", token));
        String open = Rules.script(value(j, "script_open", scriptOpen));
        String close = Rules.script(value(j, "script_close", scriptClose));
        String outer = Rules.entity(value(j, "state_outer", outerState));
        String inner = Rules.entity(value(j, "state_inner", innerState));
        String wifi = value(j, "home_wifi", homeWifi).trim();
        int distance = Rules.maxDistance(value(j, "max_distance_m", "" + maxDistance));
        String side = Rules.side(value(j, "button_side", buttonSide));
        url = newUrl;
        token = newToken;
        scriptOpen = open;
        scriptClose = close;
        outerState = outer;
        innerState = inner;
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
