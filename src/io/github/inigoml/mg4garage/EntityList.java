package io.github.inigoml.mg4garage;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The entities of Home Assistant that fit a field. */
final class EntityList {
    static final class Entry {
        final String id;
        final String name;

        Entry(String id, String name) {
            this.id = id;
            this.name = name;
        }

        String label() { return name.isEmpty() ? id : name + "\n" + id; }
    }

    private EntityList() {}

    /** @param json the answer of /api/states; null is returned if it cannot be read */
    static List<Entry> choose(String json, boolean forAction) {
        try {
            JSONArray all = new JSONArray(json);
            List<Entry> found = new ArrayList<>();
            for (int i = 0; i < all.length(); i++) {
                JSONObject entity = all.getJSONObject(i);
                String id = entity.getString("entity_id");
                JSONObject attributes = entity.optJSONObject("attributes");
                String deviceClass = attributes == null ? "" : attributes.optString("device_class", "");
                if (!Rules.offered(forAction, id, deviceClass)) continue;
                found.add(new Entry(id, attributes == null ? "" : attributes.optString("friendly_name", "")));
            }
            Collator order = Collator.getInstance();
            Collections.sort(found, (a, b) -> order.compare(a.label(), b.label()));
            return found;
        } catch (JSONException e) {
            return null;
        }
    }
}
