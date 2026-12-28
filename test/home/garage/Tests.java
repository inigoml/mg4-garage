package home.garage;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

public final class Tests {
    static int failures, total;

    static void check(String name, Object expected, Object real) {
        total++;
        boolean ok = expected == null ? real == null : expected.equals(real);
        if (!ok) failures++;
        System.out.println((ok ? "ok    " : "FAIL  ") + name + (ok ? "" : ": expected " + expected + ", got " + real));
    }

    static void rejects(String name, Runnable r) {
        String real = "accepted";
        try { r.run(); } catch (IllegalArgumentException e) { real = "rejected"; }
        check(name, "rejected", real);
    }

    /** Every language has the same keys and placeholders as English. */
    static void strings(String res) throws Exception {
        java.util.Map<String, String> base = keys(res + "/values/strings.xml");
        check("there are base strings", true, base.size() > 40);
        for (String id : Rules.LANGUAGES) {
            if (id.equals("en")) continue;
            check("strings " + id, base, keys(res + "/values-" + id + "/strings.xml"));
        }
    }

    static java.util.Map<String, String> keys(String path) throws Exception {
        java.util.Map<String, String> m = new java.util.TreeMap<>();
        java.io.File f = new java.io.File(path);
        if (!f.isFile()) return m;
        org.w3c.dom.NodeList n = javax.xml.parsers.DocumentBuilderFactory.newInstance()
                .newDocumentBuilder().parse(f).getElementsByTagName("string");
        for (int i = 0; i < n.getLength(); i++) {
            org.w3c.dom.Element e = (org.w3c.dom.Element) n.item(i);
            java.util.List<String> placeholders = new ArrayList<>();
            java.util.regex.Matcher x = java.util.regex.Pattern.compile("%\\d\\$s").matcher(e.getTextContent());
            while (x.find()) placeholders.add(x.group());
            java.util.Collections.sort(placeholders);
            m.put(e.getAttribute("name"), placeholders.toString());
        }
        return m;
    }

    public static void main(String[] a) throws Exception {
        check("url without trailing slash", "https://home.example.com", Rules.url(" https://home.example.com/ "));
        check("url with port", "https://home.example.com:8123", Rules.url("https://home.example.com:8123"));
        rejects("http url", () -> Rules.url("http://home.example.com"));
        rejects("url with user", () -> Rules.url("https://x@otra.com"));
        rejects("empty url", () -> Rules.url(null));
        check("token", "aa.b-b.c_c", Rules.token(" aa.b-b.c_c\n"));
        rejects("sample token", () -> Rules.token("PASTE_THE_TOKEN_HERE"));
        rejects("token with a line break", () -> Rules.token("a.b.c\nX-Other: 1"));
        check("script with prefix", "garaje_abrir", Rules.script("script.garaje_abrir"));
        rejects("script with a path", () -> Rules.script("../homeassistant/stop"));
        check("distance 0", 0, Rules.maxDistance("0"));
        rejects("negative distance", () -> Rules.maxDistance("-1"));
        rejects("distance as text", () -> Rules.maxDistance("near"));

        double d = Rules.distanceM(40.0, -3.0, 40.0045, -3.0); // 0.0045° of latitude = 500.4 m
        check("known distance", true, Math.abs(d - 500.4) < 1);
        check("near and fresh", Rules.Decision.OPEN, Rules.decide(false, 499.0, true, 500));
        check("exactly at the limit", Rules.Decision.OPEN, Rules.decide(false, 500.0, true, 500));
        check("far", Rules.Decision.TOO_FAR, Rules.decide(false, 501.0, true, 500));
        check("near but stale", Rules.Decision.ASK, Rules.decide(false, 10.0, false, 500));
        check("far and stale", Rules.Decision.ASK, Rules.decide(false, 9000.0, false, 500));
        check("no position", Rules.Decision.ASK, Rules.decide(false, null, false, 500));
        check("corrupt position", Rules.Decision.ASK, Rules.decide(false, Double.NaN, true, 500));
        check("no limit", Rules.Decision.OPEN, Rules.decide(false, null, false, 0));
        check("home wifi without position", Rules.Decision.OPEN, Rules.decide(true, null, false, 500));
        check("home wifi overrides the GPS", Rules.Decision.OPEN, Rules.decide(true, 9000.0, true, 500));

        check("wifi with Android quotes", "My Home", Rules.wifiName("\"My Home\""));
        check("unknown wifi", null, Rules.wifiName("<unknown ssid>"));
        check("empty wifi", null, Rules.wifiName("\"\""));
        check("null wifi", null, Rules.wifiName(null));
        check("wifi matches", true, Rules.isHomeWifi("My Home", "My Home"));
        check("wifi in a list", true, Rules.isHomeWifi("Home_5G", "Home, Home_5G"));
        check("wifi with a comma in the name", true, Rules.isHomeWifi("Home, floor 1", "Home, floor 1"));
        check("similar wifi", false, Rules.isHomeWifi("Home", "Home_5G"));
        check("wifi is case sensitive", false, Rules.isHomeWifi("home", "Home"));
        check("no wifi configured", false, Rules.isHomeWifi("Home", ""));
        check("no wifi connection", false, Rules.isHomeWifi(null, "Home"));
        check("add the first wifi", "Home", Rules.addWifi("", "Home"));
        check("add another wifi", "Home, Home_5G", Rules.addWifi("Home", "Home_5G"));
        check("do not repeat a wifi", "Home", Rules.addWifi("Home", "Home"));
        check("recent position", true, Rules.isFresh(5_000, 10));
        check("old position", false, Rules.isFresh(16_000, 10));
        check("vague position", false, Rules.isFresh(1_000, 800));
        check("clock going backwards", false, Rules.isFresh(-1, 10));

        check("cerrada", Rules.DoorState.CLOSED, Rules.doorState("cerrada"));
        check("abierta", Rules.DoorState.OPEN, Rules.doorState("abierta"));
        check("abriendo", Rules.DoorState.OPENING, Rules.doorState("abriendo"));
        check("cerrando", Rules.DoorState.CLOSING, Rules.doorState("cerrando"));
        check("stopped while opening", Rules.DoorState.STOPPED, Rules.doorState("parada_abriendo"));
        check("stopped while closing", Rules.DoorState.STOPPED, Rules.doorState("parada_cerrando"));
        for (String odd : new String[] {"unavailable", "unknown", "", "Abierta", null}) {
            check("no data: " + odd, Rules.DoorState.NO_DATA, Rules.doorState(odd));
        }

        check("13 languages", 13, Rules.LANGUAGES.length);
        check("car language", "fr", Rules.language("", "fr"));
        check("chosen language wins", "el", Rules.language("el", "fr"));
        check("norwegian no", "nb", Rules.language("", "no"));
        check("norwegian nn", "nb", Rules.language("", "nn"));
        check("not in the list", "en", Rules.language("", "zh"));
        check("invalid choice", "es", Rules.language("xx", "es"));
        check("null choice", "es", Rules.language(null, "es"));
        check("car without language", "en", Rules.language("", ""));

        check("entity", "input_select.garaje_exterior_estado", Rules.entity(" input_select.garaje_exterior_estado "));
        rejects("entity with a path", () -> Rules.entity("input_select.a/../../config"));
        rejects("entity of another domain", () -> Rules.entity("lock.front_door"));
        rejects("empty entity", () -> Rules.entity(""));
        check("right side", "right", Rules.side(" Right "));
        check("left side", "left", Rules.side("left"));
        check("odd side", "left", Rules.side("top"));
        check("null side", "left", Rules.side(null));
        check("metres", "499 m", Rules.metres(499.2, java.util.Locale.ENGLISH));
        check("km in English", "1.5 km", Rules.metres(1500, java.util.Locale.ENGLISH));
        check("km in Spanish", "1,5 km", Rules.metres(1500, new java.util.Locale("es")));
        try {
            Rules.url("http://x");
        } catch (Rules.Invalid e) {
            check("the error names the field", Rules.Field.URL, e.field);
        }
        java.util.Map<String, Object> old = new java.util.HashMap<>();
        old.put("url", "https://home.example.com");
        old.put("token", "a.b.c");
        old.put("script_abrir", "open_x");
        old.put("script_cerrar", "close_x");
        old.put("wifi_casa", "Home");
        old.put("distancia_max_m", 250);
        old.put("pos_lat", "40.0");
        old.put("pos_lon", "-3.0");
        old.put("pos_hora", 123L);
        java.util.Map<String, Object> moved = new java.util.TreeMap<>();
        moved.put("url", "https://home.example.com");
        moved.put("token", "a.b.c");
        moved.put("script_open", "open_x");
        moved.put("script_close", "close_x");
        moved.put("home_wifi", "Home");
        moved.put("max_distance_m", 250);
        moved.put("pos_lat", "40.0");
        moved.put("pos_lon", "-3.0");
        moved.put("pos_time", 123L);
        check("settings of version 1.1 keep their values", moved, new java.util.TreeMap<>(Rules.migrate(old)));
        check("nothing to migrate", 0, Rules.migrate(new java.util.HashMap<>()).size());
        check("old json name", "script_abrir", Rules.legacyName("script_open"));
        check("old json wifi name", "wifi_casa", Rules.legacyName("home_wifi"));
        check("json name that did not change", "url", Rules.legacyName("url"));

        strings(a[0]);

        List<String> requests = new ArrayList<>();
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.setExecutor(Executors.newCachedThreadPool());
        s.createContext("/", x -> {
            String path = x.getRequestURI().getPath();
            String body = new String(x.getRequestBody().readAllBytes(), "UTF-8");
            synchronized (requests) {
                requests.add(x.getRequestMethod() + " " + path + " " + x.getRequestHeaders().getFirst("Authorization") + " " + body);
            }
            int code = 200;
            if (!"Bearer a.b.c".equals(x.getRequestHeaders().getFirst("Authorization"))) code = 401;
            else if (path.endsWith("no_existe")) code = x.getRequestMethod().equals("POST") ? 400 : 404;
            else if (path.endsWith("roto")) code = 500;
            else if (path.endsWith("redirige")) { code = 302; x.getResponseHeaders().add("Location", "/otra"); }
            else if (path.endsWith("lento")) { try { Thread.sleep(1500); } catch (InterruptedException e) { } }
            byte[] r = "[]".getBytes();
            x.sendResponseHeaders(code, r.length);
            x.getResponseBody().write(r);
            x.close();
        });
        s.start();
        String base = "http://127.0.0.1:" + s.getAddress().getPort();
        HaClient ha = new HaClient(base, "a.b.c", 1000, 500);

        check("command accepted", HaClient.Status.OK, ha.runScript("garaje_abrir", null).status);
        check("exact request", "POST /api/services/script/garaje_abrir Bearer a.b.c {}", requests.get(0));
        ha.runScript("garaje_abrir", "exterior");
        check("open only the outer door", "POST /api/services/script/garaje_abrir Bearer a.b.c {\"puertas\":[\"exterior\"]}", requests.get(requests.size() - 1));
        ha.runScript("garaje_cerrar", "interior");
        check("close only the inner door", "POST /api/services/script/garaje_cerrar Bearer a.b.c {\"puertas\":[\"interior\"]}", requests.get(requests.size() - 1));
        rejects("unknown door", () -> ha.runScript("garaje_abrir", "rear"));
        for (int i = 0; i < 3; i++) {
            check("polls in a row " + i, HaClient.Status.OK, ha.status("input_select.garaje_exterior_estado").status);
        }
        check("command after polling", HaClient.Status.OK, ha.runScript("garaje_cerrar", null).status);
        check("bad token", HaClient.Status.TOKEN, new HaClient(base, "x.y.z", 1000, 500).runScript("garaje_abrir", null).status);
        check("missing script", HaClient.Status.NOT_FOUND, ha.runScript("no_existe", null).status);
        check("missing entity", HaClient.Status.NOT_FOUND, ha.status("script.no_existe").status);
        check("script error", HaClient.Status.REJECTED, ha.runScript("roto", null).status);
        int before = requests.size();
        check("does not follow redirects", HaClient.Status.REJECTED, ha.runScript("redirige", null).status);
        check("a single request on redirect", before + 1, requests.size());
        before = requests.size();
        check("late response", HaClient.Status.NO_RESPONSE, ha.runScript("lento", null).status);
        Thread.sleep(300);
        check("does not retry the command", before + 1, requests.size());
        s.stop(0);
        check("server down", HaClient.Status.NO_CONNECTION, ha.runScript("garaje_abrir", null).status);

        System.out.println(total + " tests, " + failures + " failures");
        System.exit(failures == 0 ? 0 : 1);
    }
}
