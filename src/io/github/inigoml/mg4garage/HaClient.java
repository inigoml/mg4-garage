package io.github.inigoml.mg4garage;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.SSLException;

/** Minimal client for the Home Assistant REST API. It never retries: a command must not arrive twice. */
final class HaClient {
    enum Status { OK, TOKEN, NOT_FOUND, REJECTED, NO_CONNECTION, CERTIFICATE, NO_RESPONSE }

    static final class Response {
        final Status status;
        final int code;
        final String body;

        Response(Status status, int code, String body) {
            this.status = status;
            this.code = code;
            this.body = body;
        }

        boolean ok() { return status == Status.OK; }
    }

    static final int SMALL_BODY = 262_144;
    /** The list of every entity of a large home. */
    private static final int LARGE_BODY = 16 * 1024 * 1024;

    private final String base;
    /** Long-lived token, or null with a login. */
    private final String token;
    /** Refresh token of the login, or null with a long-lived token. */
    private final String refreshToken;
    private final int connectMs;
    private final int readMs;

    HaClient(String base, String token) { this(base, token, 8_000, 15_000); }

    HaClient(String base, String token, int connectMs, int readMs) {
        this(base, token, null, connectMs, readMs);
    }

    private HaClient(String base, String token, String refreshToken, int connectMs, int readMs) {
        this.base = base;
        this.token = token;
        this.refreshToken = refreshToken;
        this.connectMs = connectMs;
        this.readMs = readMs;
    }

    /** A client that uses the login of a user instead of a long-lived token. */
    static HaClient login(String base, String refreshToken, int connectMs, int readMs) {
        return new HaClient(base, null, refreshToken, connectMs, readMs);
    }

    /**
     * @param action "script.x" or "cover.x"
     * @param door the id a script receives to move one door, or null
     */
    Response run(String action, boolean opens, String door) {
        int dot = action.indexOf('.');
        String name = action.substring(dot + 1);
        if (action.startsWith("cover.")) {
            if (door != null) throw new IllegalArgumentException("a cover takes no door");
            return request("POST", "/api/services/cover/" + (opens ? "open_cover" : "close_cover"),
                    "{\"entity_id\":\"" + action + "\"}", SMALL_BODY);
        }
        String payload = door == null ? "{}" : "{\"puertas\":[\"" + Rules.doorId(door) + "\"]}";
        return request("POST", "/api/services/script/" + name, payload, SMALL_BODY);
    }

    Response status(String entity) { return request("GET", "/api/states/" + entity, null, SMALL_BODY); }

    /** Every entity with its state and attributes. */
    Response entities() { return request("GET", "/api/states", null, LARGE_BODY); }

    private Response request(String method, String path, String payload, int limit) {
        String bearer = token;
        if (bearer == null) {
            Response access = HaAuth.accessToken(base, refreshToken, connectMs, readMs);
            if (!access.ok()) return access; // nothing has been sent
            bearer = access.body;
        }
        Response r = send(base + path, method, bearer, payload, "application/json", connectMs, readMs, limit);
        if (r.status == Status.TOKEN && token == null) HaAuth.forget();
        return r;
    }

    /** One request, without retries. @param bearer null for the login itself */
    static Response send(String url, String method, String bearer, String payload, String type,
            int connectMs, int readMs, int limit) {
        HttpURLConnection c = null;
        boolean sent = false;
        boolean reuse = false;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(connectMs);
            c.setReadTimeout(readMs);
            c.setInstanceFollowRedirects(false); // the token must not end up at another address
            c.setUseCaches(false);
            c.setRequestMethod(method);
            if (bearer != null) c.setRequestProperty("Authorization", "Bearer " + bearer);
            c.setRequestProperty("Accept", "application/json");
            boolean post = payload != null;
            if (post) {
                byte[] body = payload.getBytes(StandardCharsets.UTF_8);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", type);
                c.setFixedLengthStreamingMode(body.length); // prevents automatic resends
                c.connect();
                sent = true;
                c.getOutputStream().write(body);
                c.getOutputStream().close();
            } else {
                c.connect();
            }
            int code = c.getResponseCode();
            String text = load(c, code, limit);
            // State is polled every few seconds, so that connection is reused. Commands are not.
            reuse = !post && code == 200;
            return new Response(classify(code, post), code, text);
        } catch (SSLException e) {
            return new Response(sent ? Status.NO_RESPONSE : Status.CERTIFICATE, 0, "");
        } catch (SocketTimeoutException e) {
            return new Response(sent ? Status.NO_RESPONSE : Status.NO_CONNECTION, 0, "");
        } catch (IOException e) {
            return new Response(sent ? Status.NO_RESPONSE : Status.NO_CONNECTION, 0, "");
        } finally {
            if (c != null && !reuse) c.disconnect();
        }
    }

    private static Status classify(int code, boolean post) {
        if (code == 200 || code == 201) return Status.OK;
        if (code == 401) return Status.TOKEN;
        // Home Assistant answers 400 when the script.xxx service does not exist.
        if (code == 404 || (post && code == 400)) return Status.NOT_FOUND;
        return Status.REJECTED;
    }

    private static String load(HttpURLConnection c, int code, int limit) {
        try (InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream()) {
            if (in == null) return "";
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0 && out.size() < limit) out.write(b, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return ""; // we already have the response code, which is what matters
        }
    }
}
