package home.garage;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Rules with no Android dependencies: settings, door state, language and distance limit. */
final class Rules {
    static final int DEFAULT_DISTANCE_M = 500;
    /** A position older or vaguer than this does not count as fresh. */
    static final long MAX_AGE_MS = 15_000;
    static final float MAX_ACCURACY_M = 200f;

    static final String OUTER = "exterior";
    static final String INNER = "interior";

    /** Translated languages. The first one is used when the car's is not among them. */
    static final String[] LANGUAGES = {"en", "es", "fr", "it", "pl", "nl", "de", "pt", "el", "nb", "da", "sv", "fi"};

    private static final Pattern URL = Pattern.compile("https://[A-Za-z0-9.-]+(:[0-9]{1,5})?");
    private static final Pattern TOKEN =
            Pattern.compile("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+");
    private static final Pattern SCRIPT = Pattern.compile("[a-z0-9_]+");
    private static final Pattern ENTITY = Pattern.compile("input_select\\.[a-z0-9_]+");

    enum Decision { OPEN, ASK, TOO_FAR }

    enum DoorState { CLOSED, OPEN, OPENING, CLOSING, STOPPED, NO_DATA }

    enum Field { URL, TOKEN, SCRIPT, ENTITY, DISTANCE, JSON }

    /** Invalid setting. The screen decides which words and language explain it. */
    static final class Invalid extends IllegalArgumentException {
        final Field field;
        final String value;

        Invalid(Field field, String value) {
            super(field.name()); // without the value: it may be the token
            this.field = field;
            this.value = value;
        }
    }

    /** Names that version 1.1 used, keyed by the current ones. It wrote them on the device and in garaje.json. */
    private static final String[][] LEGACY_NAMES = {
        {"url", "url"}, {"token", "token"}, {"script_open", "script_abrir"}, {"script_close", "script_cerrar"},
        {"home_wifi", "wifi_casa"}, {"max_distance_m", "distancia_max_m"},
        {"pos_lat", "pos_lat"}, {"pos_lon", "pos_lon"}, {"pos_time", "pos_hora"},
    };

    private Rules() {}

    static String legacyName(String key) {
        for (String[] n : LEGACY_NAMES) if (n[0].equals(key)) return n[1];
        return key;
    }

    /** Settings saved by version 1.1, under their current names. */
    static Map<String, Object> migrate(Map<String, ?> old) {
        Map<String, Object> moved = new HashMap<>();
        for (String[] n : LEGACY_NAMES) {
            Object value = old.get(n[1]);
            if (value != null) moved.put(n[0], value);
        }
        return moved;
    }

    /** Returns the normalised address. */
    static String url(String text) {
        String u = text == null ? "" : text.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        if (!URL.matcher(u).matches()) throw new Invalid(Field.URL, u);
        return u;
    }

    static String token(String text) {
        String t = text == null ? "" : text.trim();
        if (!TOKEN.matcher(t).matches()) throw new Invalid(Field.TOKEN, "");
        return t;
    }

    /** Accepts "script.garaje_abrir" or "garaje_abrir" and returns "garaje_abrir". */
    static String script(String text) {
        String s = text == null ? "" : text.trim();
        if (s.startsWith("script.")) s = s.substring("script.".length());
        if (!SCRIPT.matcher(s).matches()) throw new Invalid(Field.SCRIPT, s);
        return s;
    }

    /** The entity that holds the state of a door. */
    static String entity(String text) {
        String e = text == null ? "" : text.trim();
        if (!ENTITY.matcher(e).matches()) throw new Invalid(Field.ENTITY, e);
        return e;
    }

    /** Metres; 0 turns the limit off. */
    static int maxDistance(String text) {
        try {
            int m = Integer.parseInt(text.trim());
            if (m >= 0 && m <= 100_000) return m;
        } catch (RuntimeException ignored) {
            // falls through to the common error
        }
        throw new Invalid(Field.DISTANCE, text);
    }

    /** Side of the Open and Close buttons: "right" or, for anything else, "left". */
    static String side(String text) {
        return text != null && text.trim().equalsIgnoreCase("right") ? "right" : "left";
    }

    static DoorState doorState(String status) {
        if (status == null) return DoorState.NO_DATA;
        switch (status) {
            case "cerrada": return DoorState.CLOSED;
            case "abierta": return DoorState.OPEN;
            case "abriendo": return DoorState.OPENING;
            case "cerrando": return DoorState.CLOSING;
            case "parada_abriendo":
            case "parada_cerrando": return DoorState.STOPPED;
            default: return DoorState.NO_DATA;
        }
    }

    /**
     * App language: the one chosen in Settings; otherwise the car's; English if that is not translated.
     *
     * @param choice empty = the car's language
     */
    static String language(String choice, String carLanguage) {
        if (isTranslated(choice)) return choice;
        // Android calls "no" or "nn" some variants of Norwegian that share the translation.
        String c = "no".equals(carLanguage) || "nn".equals(carLanguage) ? "nb" : carLanguage;
        return isTranslated(c) ? c : LANGUAGES[0];
    }

    private static boolean isTranslated(String id) {
        for (String s : LANGUAGES) if (s.equals(id)) return true;
        return false;
    }

    static double distanceM(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.pow(Math.sin(dLat / 2), 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.pow(Math.sin(dLon / 2), 2);
        return 2 * 6_371_000 * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    static boolean isFresh(long ageMs, float precisionM) {
        return ageMs >= 0 && ageMs <= MAX_AGE_MS && precisionM <= MAX_ACCURACY_M;
    }

    /**
     * The home Wi-Fi is enough to open. Without it only a fresh position can block: with no GPS the app
     * always asks, so that nobody gets locked in the garage.
     *
     * @param distance null if no position is known
     */
    static Decision decide(boolean onHomeWifi, Double distance, boolean current, int max) {
        if (max == 0 || onHomeWifi) return Decision.OPEN;
        if (!current || distance == null || distance.isNaN()) return Decision.ASK;
        return distance > max ? Decision.TOO_FAR : Decision.OPEN;
    }

    /** Network name from the SSID that Android gives, or null if unknown. */
    static String wifiName(String ssid) {
        if (ssid == null || ssid.equals("<unknown ssid>")) return null;
        String s = ssid;
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length() - 1);
        return s.isEmpty() ? null : s;
    }

    /** homeNames: one or several names separated by commas. */
    static boolean isHomeWifi(String current, String homeNames) {
        if (current == null) return false;
        if (homeNames.trim().equals(current.trim())) return true; // a name may contain commas
        for (String s : homeNames.split(",")) {
            if (!s.trim().isEmpty() && s.trim().equals(current.trim())) return true;
        }
        return false;
    }

    static String addWifi(String homeNames, String added) {
        if (isHomeWifi(added, homeNames)) return homeNames;
        return homeNames.trim().isEmpty() ? added : homeNames.trim() + ", " + added;
    }

    static String metres(double m, Locale language) {
        return m < 1000 ? Math.round(m) + " m" : String.format(language, "%.1f km", m / 1000);
    }
}
