package io.github.inigoml.mg4garage;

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

    static String size(int[] s) {
        return s[0] + "x" + s[1];
    }

    static String pair(String[] p) {
        return p[0] + "/" + p[1];
    }

    /** Every language has the same keys and placeholders as English. */
    static void strings(String res) throws Exception {
        java.util.Map<String, String> base = keys(res + "/values/strings.xml");
        check("there are base strings", true, base.size() > 40);
        for (String id : Rules.LANGUAGES) {
            if (id.equals("en")) continue;
            check("strings " + id, base, keys(res + "/values-" + id + "/strings.xml"));
        }
        // The name under the icon tells it apart from other garage apps.
        for (String id : Rules.LANGUAGES) {
            String folder = id.equals("en") ? "/values" : "/values-" + id;
            check("name " + id, true, text(res + folder + "/strings.xml", "app_name").startsWith("MG4 "));
        }
    }

    static String text(String path, String key) throws Exception {
        org.w3c.dom.NodeList n = javax.xml.parsers.DocumentBuilderFactory.newInstance()
                .newDocumentBuilder().parse(new java.io.File(path)).getElementsByTagName("string");
        for (int i = 0; i < n.getLength(); i++) {
            org.w3c.dom.Element e = (org.w3c.dom.Element) n.item(i);
            if (e.getAttribute("name").equals(key)) return e.getTextContent();
        }
        return "";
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

    static void updates() throws Exception {
        check("version from the release page", "2.2", Update.version("https://github.com/o/r/releases/tag/v2.2"));
        check("no release yet", null, Update.version("https://github.com/o/r/releases"));
        check("tag that is not a plain version", null, Update.version("https://github.com/o/r/releases/tag/v2.2-rc1"));
        check("no redirect at all", null, Update.version(null));
        check("next version", true, Update.newer("2.2", "2.1"));
        check("same version", false, Update.newer("2.1", "2.1"));
        check("older version", false, Update.newer("2.0", "2.1"));
        check("two digits are not decimals", true, Update.newer("2.10", "2.9"));
        check("patch version", true, Update.newer("2.1.1", "2.1"));
        check("shorter but newer", true, Update.newer("2.1", "2.0.9"));
        check("next major", true, Update.newer("3", "2.9"));
        check("apk of a release", "https://github.com/o/r/releases/download/v2.2/mg4-garage-2.2.apk",
                Update.apkUrl("https://github.com/o/r", "2.2"));

        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String base = "http://127.0.0.1:" + s.getAddress().getPort();
        byte[] apk = "PK not really an apk".getBytes();
        s.createContext("/", x -> {
            String path = x.getRequestURI().getPath();
            String location = path.equals("/repo/releases/latest") ? base + "/repo/releases/tag/v9.1"
                    : path.equals("/empty/releases/latest") ? base + "/empty/releases"
                    : path.equals("/repo/releases/download/v9.1/mg4-garage-9.1.apk") ? base + "/blob" : null;
            if (location != null) {
                x.getResponseHeaders().add("Location", location);
                x.sendResponseHeaders(302, -1);
            } else if (path.equals("/blob")) {
                x.sendResponseHeaders(200, apk.length);
                x.getResponseBody().write(apk);
            } else if (path.equals("/cut")) {
                x.sendResponseHeaders(200, apk.length + 100);
                x.getResponseBody().write(apk);
            } else {
                x.sendResponseHeaders(404, -1);
            }
            x.close();
        });
        s.start();
        check("latest release", "9.1", Update.latest(base + "/repo", 1000, 500));
        check("repository with no release", "error", attempt(() -> Update.latest(base + "/empty", 1000, 500)));
        check("repository that is not there", "error", attempt(() -> Update.latest(base + "/gone", 1000, 500)));
        check("download follows the redirect", new String(apk),
                attempt(() -> new String(Update.download(Update.apkUrl(base + "/repo", "9.1"), 1000, 1000, 500))));
        check("download that is not there", "error", attempt(() -> new String(Update.download(base + "/no", 1000, 1000, 500))));
        check("download cut short", "error", attempt(() -> new String(Update.download(base + "/cut", 1000, 1000, 500))));
        check("download too big", "error", attempt(() -> new String(Update.download(base + "/blob", 5, 1000, 500))));
        s.stop(0);
        check("no network", "error", attempt(() -> Update.latest(base + "/repo", 1000, 500)));
    }

    static String attempt(java.util.concurrent.Callable<String> c) {
        try {
            return c.call();
        } catch (java.io.IOException e) {
            return "error";
        } catch (Exception e) {
            return e.toString();
        }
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
        check("script", "script.garaje_abrir", Rules.action(" script.garaje_abrir "));
        check("script without prefix", "script.garaje_abrir", Rules.action("garaje_abrir"));
        check("cover", "cover.garage", Rules.action("cover.garage"));
        rejects("action of another domain", () -> Rules.action("switch.relay"));
        rejects("action with a path", () -> Rules.action("../homeassistant/stop"));
        rejects("empty action", () -> Rules.action(" "));
        check("own action not set", "", Rules.optionalAction("  "));
        check("own action", "cover.left", Rules.optionalAction("cover.left"));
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

        check("open", Rules.DoorState.OPEN, Rules.doorState("open"));
        check("closed", Rules.DoorState.CLOSED, Rules.doorState("closed"));
        check("opening", Rules.DoorState.OPENING, Rules.doorState("opening"));
        check("closing", Rules.DoorState.CLOSING, Rules.doorState("closing"));
        check("sensor on", Rules.DoorState.OPEN, Rules.doorState("on"));
        check("sensor off", Rules.DoorState.CLOSED, Rules.doorState("off"));

        check("polls with a good answer", true, Rules.keepPolling(0));
        check("one rejection is retried: an access token may be stale", true, Rules.keepPolling(1));
        check("stops after two: Home Assistant counts failed logins", false, Rules.keepPolling(2));

        java.util.Locale deviceLocale = java.util.Locale.getDefault();
        java.util.Locale.setDefault(new java.util.Locale("tr", "TR"));
        check("capitals read the same on a Turkish device", "light right",
                Rules.theme("LIGHT") + " " + Rules.side("RIGHT"));
        java.util.Locale.setDefault(deviceLocale);

        check("light theme", "light", Rules.theme(" Light "));
        check("automatic theme", "auto", Rules.theme("auto"));
        check("an update keeps the dark theme", "dark", Rules.theme(null));
        check("odd theme", "dark", Rules.theme("blue"));
        // Android's uiMode: 0x10 is "not night", 0x20 is "night"; the low bits say what kind of device.
        check("light stays light at night", false, Rules.dark("light", 0x23));
        check("dark stays dark by day", true, Rules.dark("dark", 0x13));
        check("automatic by day", false, Rules.dark("auto", 0x13));
        check("automatic at night", true, Rules.dark("auto", 0x23));
        check("automatic when the car does not say", true, Rules.dark("auto", 0x03));

        check("window on the MG4: half of the screen", "1280x540", size(Rules.windowSize(1920, 720, 1.25f)));
        check("bigger text needs a bigger window", "1350x630", size(Rules.windowSize(1920, 720, 1.5f)));
        check("a small screen is nearly filled", "760x420", size(Rules.windowSize(800, 480, 1f)));

        check("14 languages", 14, Rules.LANGUAGES.length);
        check("a car in Turkish", "tr", Rules.language("", "tr"));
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
        check("cover as state", "cover.garage", Rules.entity("cover.garage"));
        check("sensor as state", "binary_sensor.garage_contact", Rules.entity("binary_sensor.garage_contact"));

        check("own action wins", "cover.left/null", pair(Rules.command("script.all", "cover.left", "exterior")));
        check("no own action: the main one with the id", "script.all/exterior", pair(Rules.command("script.all", "", "exterior")));
        Rules.doorActions(2, "script.a", "script.b", new String[] {"", ""}, new String[] {"", ""});
        Rules.doorActions(2, "cover.g", "cover.g", new String[] {"cover.a", "cover.b"}, new String[] {"cover.a", "cover.b"});
        Rules.doorActions(1, "cover.g", "cover.g", new String[] {"", ""}, new String[] {"", ""});
        rejects("a cover for both doors cannot move one", () -> Rules.doorActions(2, "cover.g", "script.b",
                new String[] {"", "cover.b"}, new String[] {"", ""}));
        rejects("the same when closing", () -> Rules.doorActions(2, "script.a", "cover.g",
                new String[] {"", ""}, new String[] {"cover.a", ""}));

        check("scripts can be chosen", true, Rules.offered(true, "script.open_all", ""));
        check("garage covers can be chosen", true, Rules.offered(true, "cover.garage", "garage"));
        check("plain covers can be chosen", true, Rules.offered(true, "cover.door", ""));
        check("blinds are not offered", false, Rules.offered(true, "cover.kitchen", "blind"));
        check("switches are not offered", false, Rules.offered(true, "switch.relay", ""));
        check("helper as state", true, Rules.offered(false, "input_select.door", ""));
        check("cover as state", true, Rules.offered(false, "cover.gate", "gate"));
        check("door sensor as state", true, Rules.offered(false, "binary_sensor.contact", "garage_door"));
        check("motion sensor is not offered", false, Rules.offered(false, "binary_sensor.hall", "motion"));
        check("scripts are not a state", false, Rules.offered(false, "script.open_all", ""));

        check("authorize address",
                "https://home.example.com/auth/authorize?client_id=https%3A%2F%2Fgithub.com%2Finigoml%2Fmg4-garage"
                        + "&redirect_uri=https%3A%2F%2Fgithub.com%2Finigoml%2Fmg4-garage%2Fauth-callback"
                        + "&state=st&code_challenge=ch&code_challenge_method=S256",
                HaAuth.authorizeUrl("https://home.example.com", "st", "ch"));
        check("PKCE challenge of RFC 7636", "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
                HaAuth.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"));
        check("secrets are long", 43, HaAuth.secret().length());
        check("secrets differ", false, HaAuth.secret().equals(HaAuth.secret()));
        check("redirect recognised", true, HaAuth.isRedirect(HaAuth.REDIRECT + "?code=1"));
        check("another page is not the redirect", false, HaAuth.isRedirect("https://home.example.com/?code=1"));
        check("a longer path is not the redirect", false, HaAuth.isRedirect(HaAuth.REDIRECT + "-other?code=1"));
        check("code of the redirect", "abc 1", HaAuth.code(HaAuth.REDIRECT + "?code=abc%201&state=st", "st"));
        check("another state", null, HaAuth.code(HaAuth.REDIRECT + "?code=abc&state=bad", "st"));
        check("no code", null, HaAuth.code(HaAuth.REDIRECT + "?state=st", "st"));
        check("right side", "right", Rules.side(" Right "));
        check("left side", "left", Rules.side("left"));
        check("odd side", "left", Rules.side("top"));
        check("null side", "left", Rules.side(null));
        check("one door", 1, Rules.doorCount("1"));
        check("two doors", 2, Rules.doorCount("2"));
        check("odd number of doors", 2, Rules.doorCount("7"));
        check("no number of doors", 2, Rules.doorCount(null));
        check("door id", "cover.left-1", Rules.doorId(" cover.left-1 "));
        rejects("door id with a quote", () -> Rules.doorId("a\"b"));
        rejects("empty door id", () -> Rules.doorId(" "));
        check("door name", "Front gate", Rules.doorName(" Front gate "));
        check("no door name", "", Rules.doorName(null));
        check("long door name is cut", 30, Rules.doorName("abcdefghijabcdefghijabcdefghijabcdefghij").length());
        rejects("two doors with one id", () -> Rules.distinctDoors(2, "a", "a"));
        Rules.distinctDoors(1, "a", "a"); // the second door does not count
        check("metres", "499 m", Rules.metres(499.2, java.util.Locale.ENGLISH));
        check("km in English", "1.5 km", Rules.metres(1500, java.util.Locale.ENGLISH));
        check("km in Spanish", "1,5 km", Rules.metres(1500, new java.util.Locale("es")));
        try {
            Rules.url("http://x");
        } catch (Rules.Invalid e) {
            check("the error names the field", Rules.Field.URL, e.field);
        }
        check("old json name", "script_abrir", Rules.legacyName("script_open"));
        check("old json wifi name", "wifi_casa", Rules.legacyName("home_wifi"));
        check("json name that did not change", "url", Rules.legacyName("url"));

        strings(a[0]);

        for (Rules.Field f : new Rules.Field[] {Rules.Field.URL, Rules.Field.TOKEN, Rules.Field.LOGIN, Rules.Field.JSON}) {
            check("tab of " + f, Rules.Tab.CONNECTION, Rules.tab(f));
        }
        for (Rules.Field f : new Rules.Field[] {Rules.Field.SCRIPT, Rules.Field.ENTITY, Rules.Field.DOOR_ID,
                Rules.Field.SAME_ID, Rules.Field.DOOR_ACTION}) {
            check("tab of " + f, Rules.Tab.DOORS, Rules.tab(f));
        }
        check("tab of the distance", Rules.Tab.SAFETY, Rules.tab(Rules.Field.DISTANCE));

        updates();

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
        // The login server: "ref1" gives the good access token, "short" one that expires at once.
        s.createContext("/auth/", x -> {
            String body = new String(x.getRequestBody().readAllBytes(), "UTF-8");
            synchronized (requests) {
                requests.add(x.getRequestMethod() + " " + x.getRequestURI().getPath() + " "
                        + x.getRequestHeaders().getFirst("Authorization") + " " + body);
            }
            int code = 200;
            String answer = "{\"access_token\": \"a.b.c\", \"expires_in\": 1800, \"token_type\": \"Bearer\"}";
            if (body.contains("grant_type=authorization_code")) {
                answer = "{\"access_token\":\"a.b.c\",\"expires_in\":1800,\"refresh_token\":\"ref1\"}";
                if (!body.contains("code=good")) { code = 400; answer = "{\"error\":\"invalid_request\"}"; }
            } else if (body.contains("refresh_token=short")) {
                answer = "{\"access_token\":\"a.b.c\",\"expires_in\":30}";
            } else if (body.contains("refresh_token=stale")) {
                answer = "{\"access_token\":\"x.y.z\",\"expires_in\":1800}";
            } else if (body.contains("refresh_token=bad")) {
                code = 400;
                answer = "{\"error\":\"invalid_grant\"}";
            } else if (body.contains("refresh_token=slow")) {
                try { Thread.sleep(1500); } catch (InterruptedException e) { }
            }
            byte[] r = answer.getBytes();
            x.sendResponseHeaders(code, r.length);
            x.getResponseBody().write(r);
            x.close();
        });
        String big = "[\"" + "x".repeat(600_000) + "\"]";
        s.createContext("/api/states", x -> {
            boolean all = x.getRequestURI().getPath().equals("/api/states");
            synchronized (requests) {
                requests.add(x.getRequestMethod() + " " + x.getRequestURI().getPath() + " "
                        + x.getRequestHeaders().getFirst("Authorization") + " ");
            }
            int code = "Bearer a.b.c".equals(x.getRequestHeaders().getFirst("Authorization")) ? 200 : 401;
            if (x.getRequestURI().getPath().endsWith("no_existe")) code = 404;
            byte[] r = (all ? big : "[]").getBytes();
            x.sendResponseHeaders(code, r.length);
            x.getResponseBody().write(r);
            x.close();
        });
        s.start();
        String base = "http://127.0.0.1:" + s.getAddress().getPort();
        HaClient ha = new HaClient(base, "a.b.c", 1000, 500);

        check("command accepted", HaClient.Status.OK, ha.run("script.garaje_abrir", true, null).status);
        check("exact request", "POST /api/services/script/garaje_abrir Bearer a.b.c {}", requests.get(0));
        ha.run("script.garaje_abrir", true, "exterior");
        check("open only the outer door", "POST /api/services/script/garaje_abrir Bearer a.b.c {\"puertas\":[\"exterior\"]}", requests.get(requests.size() - 1));
        ha.run("script.garaje_cerrar", false, "interior");
        check("close only the inner door", "POST /api/services/script/garaje_cerrar Bearer a.b.c {\"puertas\":[\"interior\"]}", requests.get(requests.size() - 1));
        ha.run("script.garaje_abrir", true, "cover.left-1");
        check("door with its own id", "POST /api/services/script/garaje_abrir Bearer a.b.c {\"puertas\":[\"cover.left-1\"]}", requests.get(requests.size() - 1));
        rejects("door id that would break the request", () -> ha.run("script.garaje_abrir", true, "a\"]}"));
        for (int i = 0; i < 3; i++) {
            check("polls in a row " + i, HaClient.Status.OK, ha.status("input_select.garaje_exterior_estado").status);
        }
        check("command after polling", HaClient.Status.OK, ha.run("script.garaje_cerrar", false, null).status);
        check("bad token", HaClient.Status.TOKEN, new HaClient(base, "x.y.z", 1000, 500).run("script.garaje_abrir", true, null).status);
        check("missing script", HaClient.Status.NOT_FOUND, ha.run("script.no_existe", true, null).status);
        check("missing entity", HaClient.Status.NOT_FOUND, ha.status("script.no_existe").status);
        check("script error", HaClient.Status.REJECTED, ha.run("script.roto", true, null).status);
        int before = requests.size();
        check("does not follow redirects", HaClient.Status.REJECTED, ha.run("script.redirige", true, null).status);
        check("a single request on redirect", before + 1, requests.size());
        before = requests.size();
        check("late response", HaClient.Status.NO_RESPONSE, ha.run("script.lento", true, null).status);
        Thread.sleep(300);
        check("does not retry the command", before + 1, requests.size());
        ha.run("cover.garage", true, null);
        check("open a cover", "POST /api/services/cover/open_cover Bearer a.b.c {\"entity_id\":\"cover.garage\"}", requests.get(requests.size() - 1));
        ha.run("cover.garage", false, null);
        check("close a cover", "POST /api/services/cover/close_cover Bearer a.b.c {\"entity_id\":\"cover.garage\"}", requests.get(requests.size() - 1));
        rejects("a cover takes no door", () -> ha.run("cover.garage", true, "exterior"));
        check("the whole list of entities", big.length(), ha.entities().body.length());

        HaClient.Response login = HaAuth.login(base, "good", "ver", 1000, 500);
        check("login gives the refresh token", "ref1", login.body);
        check("code exchange", "POST /auth/token null grant_type=authorization_code&code=good&client_id=https%3A%2F%2Fgithub.com%2Finigoml%2Fmg4-garage&code_verifier=ver",
                requests.get(requests.size() - 1));
        check("rejected code", HaClient.Status.TOKEN, HaAuth.login(base, "other", "ver", 1000, 500).status);

        HaAuth.forget();
        HaClient logged = HaClient.login(base, "ref1", 1000, 500);
        before = requests.size();
        check("command with a login", HaClient.Status.OK, logged.run("script.garaje_abrir", true, null).status);
        check("refresh first", "POST /auth/token null grant_type=refresh_token&refresh_token=ref1&client_id=https%3A%2F%2Fgithub.com%2Finigoml%2Fmg4-garage",
                requests.get(before));
        check("then the command", "POST /api/services/script/garaje_abrir Bearer a.b.c {}", requests.get(before + 1));
        logged.status("input_select.garaje_exterior_estado");
        check("the access token is reused", before + 3, requests.size());

        HaClient brief = HaClient.login(base, "short", 1000, 500);
        before = requests.size();
        brief.status("input_select.x");
        brief.status("input_select.x");
        check("a token about to expire is renewed", before + 4, requests.size());

        HaClient stale = HaClient.login(base, "stale", 1000, 500);
        check("rejected access token", HaClient.Status.TOKEN, stale.status("input_select.x").status);
        before = requests.size();
        stale.status("input_select.x");
        check("and renewed the next time", true, requests.get(before).startsWith("POST /auth/token"));

        before = requests.size();
        check("expired login", HaClient.Status.TOKEN, HaClient.login(base, "bad", 1000, 500).run("script.garaje_abrir", true, null).status);
        check("expired login sends no command", before + 1, requests.size());
        check("slow login: the command was not sent", HaClient.Status.NO_CONNECTION,
                HaClient.login(base, "slow", 1000, 500).run("script.garaje_abrir", true, null).status);
        Thread.sleep(1200);

        check("logout", HaClient.Status.OK, HaAuth.logout(base, "ref1", 1000, 500).status);
        check("revoke request", "POST /auth/revoke null token=ref1", requests.get(requests.size() - 1));

        s.stop(0);
        check("login with the server down", HaClient.Status.NO_CONNECTION,
                HaClient.login(base, "other", 1000, 500).run("script.garaje_abrir", true, null).status);
        check("server down", HaClient.Status.NO_CONNECTION, ha.run("script.garaje_abrir", true, null).status);

        System.out.println(total + " tests, " + failures + " failures");
        System.exit(failures == 0 ? 0 : 1);
    }
}
