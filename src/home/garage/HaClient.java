package home.garage;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.SSLException;

/** Minimal client for the Home Assistant REST API. It never retries. */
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

    private final String base;
    private final String token;
    private final int connectMs;
    private final int readMs;

    HaClient(String base, String token) { this(base, token, 8_000, 15_000); }

    HaClient(String base, String token, int connectMs, int readMs) {
        this.base = base;
        this.token = token;
        this.connectMs = connectMs;
        this.readMs = readMs;
    }

    /** @param door "exterior", "interior" or null for both */
    Response runScript(String script, String door) {
        if (door != null && !door.equals(Rules.OUTER) && !door.equals(Rules.INNER)) {
            throw new IllegalArgumentException("door: " + door);
        }
        String payload = door == null ? "{}" : "{\"puertas\":[\"" + door + "\"]}";
        return request("POST", "/api/services/script/" + script, payload);
    }

    Response status(String entity) { return request("GET", "/api/states/" + entity, null); }

    private Response request(String method, String path, String payload) {
        HttpURLConnection c = null;
        boolean sent = false;
        boolean reuse = false;
        try {
            c = (HttpURLConnection) new URL(base + path).openConnection();
            c.setConnectTimeout(connectMs);
            c.setReadTimeout(readMs);
            c.setInstanceFollowRedirects(false); // the token must not end up at another address
            c.setUseCaches(false);
            c.setRequestMethod(method);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Accept", "application/json");
            boolean post = payload != null;
            if (post) {
                byte[] body = payload.getBytes(StandardCharsets.UTF_8);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.setFixedLengthStreamingMode(body.length); // prevents automatic resends
                c.connect();
                sent = true;
                c.getOutputStream().write(body);
                c.getOutputStream().close();
            } else {
                c.connect();
            }
            int code = c.getResponseCode();
            String text = load(c, code);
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

    private static String load(HttpURLConnection c, int code) {
        try (InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream()) {
            if (in == null) return "";
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0 && out.size() < 262_144) out.write(b, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return ""; // we already have the response code, which is what matters
        }
    }
}
