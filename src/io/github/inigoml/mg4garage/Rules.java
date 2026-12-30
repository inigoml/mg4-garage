package io.github.inigoml.mg4garage;

import java.util.Locale;
import java.util.regex.Pattern;

/** Rules with no Android dependencies: settings, door state, language and distance limit. */
final class Rules {
    static final int DEFAULT_DISTANCE_M = 500;
    /** A position older or vaguer than this does not count as fresh. */
    static final long MAX_AGE_MS = 15_000;
    static final float MAX_ACCURACY_M = 200f;

    /** What the scripts receive to move one door, unless other ids are set. */
    static final String DEFAULT_ID_1 = "exterior";
    static final String DEFAULT_ID_2 = "interior";
    private static final int MAX_NAME_LENGTH = 30;

    /** Translated languages. The first one is used when the car's is not among them. */
    static final String[] LANGUAGES = {"en", "es", "fr", "it", "pl", "nl", "de", "pt", "el", "nb", "da", "sv", "fi", "tr"};

    private static final Pattern URL = Pattern.compile("https://[A-Za-z0-9.-]+(:[0-9]{1,5})?");
    private static final Pattern TOKEN =
            Pattern.compile("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+");
    private static final Pattern SCRIPT = Pattern.compile("[a-z0-9_]+");
    /** What can be run to open or close: a script or a cover. */
    private static final Pattern ACTION = Pattern.compile("(script|cover)\\.[a-z0-9_]+");
    /** What can hold the state of a door. */
    private static final Pattern ENTITY = Pattern.compile(
            "(input_select|input_text|input_boolean|cover|binary_sensor|sensor)\\.[a-z0-9_]+");

    /** Only characters that need no escaping in the request. */
    private static final Pattern DOOR_ID = Pattern.compile("[A-Za-z0-9_.-]{1,64}");

    enum Decision { OPEN, ASK, TOO_FAR }

    enum DoorState { CLOSED, OPEN, OPENING, CLOSING, STOPPED, NO_DATA }

    enum Field { URL, TOKEN, SCRIPT, ENTITY, DOOR_ID, SAME_ID, DOOR_ACTION, LOGIN, DISTANCE, JSON }

    /** Tabs of the settings screen, in the order they are shown. */
    enum Tab { CONNECTION, DOORS, SAFETY, LOOK, ABOUT }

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

    /** Keys of the garaje.json that version 1.1 imported, by their current names. */
    private static final String[][] LEGACY_NAMES = {
        {"url", "url"}, {"token", "token"}, {"script_open", "script_abrir"}, {"script_close", "script_cerrar"},
        {"home_wifi", "wifi_casa"}, {"max_distance_m", "distancia_max_m"},
    };

    private Rules() {}

    /** The tab that holds a field, to show it when it is wrong. */
    static Tab tab(Field field) {
        switch (field) {
            case URL:
            case TOKEN:
            case LOGIN:
            case JSON: return Tab.CONNECTION;
            case DISTANCE: return Tab.SAFETY;
            default: return Tab.DOORS;
        }
    }

    static String legacyName(String key) {
        for (String[] n : LEGACY_NAMES) if (n[0].equals(key)) return n[1];
        return key;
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

    /** A script or a cover; "garaje_abrir" alone means "script.garaje_abrir". */
    static String action(String text) {
        String s = text == null ? "" : text.trim();
        if (s.indexOf('.') < 0 && !s.isEmpty()) s = "script." + s;
        if (!ACTION.matcher(s).matches()) throw new Invalid(Field.SCRIPT, s);
        return s;
    }

    /** The own action of one door; empty = the main one is used. */
    static String optionalAction(String text) {
        return text == null || text.trim().isEmpty() ? "" : action(text);
    }

    /**
     * What to run to move one door.
     *
     * @return the action, and the door id to pass to it, or null if it is the door's own action
     */
    static String[] command(String all, String own, String doorId) {
        return own.isEmpty() ? new String[] {all, doorId} : new String[] {own, null};
    }

    /** With two doors, a cover as the main action cannot move just one: each door needs its own. */
    static void doorActions(int count, String allOpen, String allClose, String[] open, String[] close) {
        if (count != 2) return;
        for (int i = 0; i < 2; i++) {
            if ((open[i].isEmpty() && allOpen.startsWith("cover."))
                    || (close[i].isEmpty() && allClose.startsWith("cover."))) {
                throw new Invalid(Field.DOOR_ACTION, String.valueOf(i + 1));
            }
        }
    }

    /**
     * Whether an entity goes in the list to choose from.
     *
     * @param forAction true to open or close, false for the state of a door
     */
    static boolean offered(boolean forAction, String entityId, String deviceClass) {
        String domain = entityId.substring(0, Math.max(0, entityId.indexOf('.')));
        if (domain.equals("cover")) {
            return deviceClass.isEmpty() || deviceClass.equals("garage") || deviceClass.equals("gate")
                    || deviceClass.equals("door");
        }
        if (forAction) return domain.equals("script");
        if (domain.equals("binary_sensor")) {
            return deviceClass.equals("garage_door") || deviceClass.equals("door") || deviceClass.equals("opening");
        }
        return domain.equals("input_select");
    }

    /** The entity that holds the state of a door. */
    static String entity(String text) {
        String e = text == null ? "" : text.trim();
        if (!ENTITY.matcher(e).matches()) throw new Invalid(Field.ENTITY, e);
        return e;
    }

    /** One or two doors; two unless it says one. */
    static int doorCount(String text) {
        return text != null && text.trim().equals("1") ? 1 : 2;
    }

    static String doorId(String text) {
        String id = text == null ? "" : text.trim();
        if (!DOOR_ID.matcher(id).matches()) throw new Invalid(Field.DOOR_ID, id);
        return id;
    }

    /** Name given to a door; empty = the translated default. */
    static String doorName(String text) {
        String name = text == null ? "" : text.trim();
        return name.length() > MAX_NAME_LENGTH ? name.substring(0, MAX_NAME_LENGTH).trim() : name;
    }

    /** Two doors with one id would move together. */
    static void distinctDoors(int count, String first, String second) {
        if (count == 2 && first.equals(second)) throw new Invalid(Field.SAME_ID, second);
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

    /** "light", "dark" or "auto" (what the car says). Dark is the default, as in 2.0. */
    static String theme(String text) {
        String t = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        return t.equals("light") || t.equals("auto") ? t : "dark";
    }

    /**
     * @param uiMode Android's Configuration.uiMode. In automatic, only an explicit "not night" gives the
     *               light theme: a car that says nothing keeps the dark one.
     */
    static boolean dark(String theme, int uiMode) {
        if (theme.equals("auto")) return (uiMode & 0x30) != 0x10;
        return theme.equals("dark");
    }

    /**
     * Width and height in pixels of window mode: two thirds by three quarters, half of the screen, and
     * never smaller than what the screens need.
     */
    static int[] windowSize(int screenWidth, int screenHeight, float density) {
        return new int[] {windowSide(screenWidth * 2 / 3, 900 * density, screenWidth),
                windowSide(screenHeight * 3 / 4, 420 * density, screenHeight)};
    }

    private static int windowSide(int preferred, float needed, int screen) {
        return Math.max(preferred, Math.min(Math.round(needed), screen * 95 / 100));
    }

    /**
     * Whether to go on asking for the state after the login or token was refused. Each refusal counts
     * as a failed login in Home Assistant, which can end up banning the address.
     */
    static boolean keepPolling(int refusalsInARow) { return refusalsInARow < 2; }

    static DoorState doorState(String status) {
        if (status == null) return DoorState.NO_DATA;
        switch (status) {
            // Spanish values from the example package, then the ones of covers and contact sensors.
            case "cerrada":
            case "closed":
            case "off": return DoorState.CLOSED;
            case "abierta":
            case "open":
            case "on": return DoorState.OPEN;
            case "abriendo":
            case "opening": return DoorState.OPENING;
            case "cerrando":
            case "closing": return DoorState.CLOSING;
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
