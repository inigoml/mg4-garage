package io.github.inigoml.mg4garage;

import android.content.Context;
import android.content.res.Configuration;
import java.util.Locale;

/** App language and the texts that depend on a result. */
final class Texts {
    /** Same order as Rules.LANGUAGES, each written in its own language. */
    static final String[] NAMES = {"English", "Español", "Français", "Italiano", "Polski", "Nederlands",
            "Deutsch", "Português", "Ελληνικά", "Norsk (bokmål)", "Dansk", "Svenska", "Suomi", "Türkçe"};

    private Texts() {}

    /** Returns a context whose strings come out in the right language. */
    static Context wrap(Context base) {
        String carLanguage = base.getResources().getConfiguration().getLocales().get(0).getLanguage();
        String id = Rules.language(AppSettings.load(base).language, carLanguage);
        Configuration c = new Configuration(base.getResources().getConfiguration());
        c.setLocale(id.equals("pt") ? new Locale("pt", "PT") : new Locale(id));
        return base.createConfigurationContext(c);
    }

    static Locale language(Context c) {
        return c.getResources().getConfiguration().getLocales().get(0);
    }

    static String message(Context c, HaClient.Response r) {
        switch (r.status) {
            case OK: return c.getString(R.string.ok);
            case TOKEN: return c.getString(R.string.error_token);
            case NOT_FOUND: return c.getString(R.string.error_not_found);
            case NO_CONNECTION: return c.getString(R.string.error_no_connection);
            case CERTIFICATE: return c.getString(R.string.error_certificate);
            case NO_RESPONSE: return c.getString(R.string.error_no_response);
            default: return c.getString(R.string.error_other, String.valueOf(r.code));
        }
    }

    static String invalid(Context c, Rules.Invalid e) {
        switch (e.field) {
            case URL: return c.getString(R.string.invalid_url);
            case TOKEN: return c.getString(R.string.invalid_token);
            case SCRIPT: return c.getString(R.string.invalid_script, e.value);
            case ENTITY: return c.getString(R.string.invalid_entity, e.value);
            case DOOR_ID: return c.getString(R.string.invalid_door_id, e.value);
            case SAME_ID: return c.getString(R.string.same_door_id);
            case LOGIN: return c.getString(R.string.need_login);
            case DOOR_ACTION: return c.getString(R.string.door_action_needed, e.value);
            case DISTANCE: return c.getString(R.string.invalid_distance);
            default: return c.getString(R.string.invalid_json);
        }
    }

    static int doorState(Rules.DoorState e) {
        switch (e) {
            case CLOSED: return R.string.state_closed;
            case OPEN: return R.string.state_open;
            case OPENING: return R.string.state_opening;
            case CLOSING: return R.string.state_closing;
            case STOPPED: return R.string.state_stopped;
            default: return R.string.state_no_data;
        }
    }
}
