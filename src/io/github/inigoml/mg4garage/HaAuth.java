package io.github.inigoml.mg4garage;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Login with a Home Assistant user (OAuth 2 with PKCE). The app keeps the refresh token; each request
 * uses a short-lived access token, renewed before it expires.
 */
final class HaAuth {
    /** Identifies the app to Home Assistant. Nothing is downloaded from it. */
    static final String CLIENT_ID = "https://github.com/inigoml/mg4-garage";
    /** Never loaded: the login screen stops there and reads the code. Same host as the client id. */
    static final String REDIRECT = CLIENT_ID + "/auth-callback";

    private static final long EXPIRY_MARGIN_S = 60;

    // The last access token. Two clocks: one does not run while the car sleeps, the other can be changed.
    private static String cachedFor;
    private static String cached;
    private static long untilNano;
    private static long untilClock;

    private HaAuth() {}

    static String authorizeUrl(String base, String state, String challenge) {
        return base + "/auth/authorize?" + form("client_id", CLIENT_ID, "redirect_uri", REDIRECT,
                "state", state, "code_challenge", challenge, "code_challenge_method", "S256");
    }

    /** A random value for "state" and for the PKCE verifier. */
    static String secret() {
        byte[] b = new byte[32];
        new SecureRandom().nextBytes(b);
        return base64Url(b);
    }

    static String challenge(String verifier) {
        try {
            return base64Url(MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean isRedirect(String url) {
        return url.equals(REDIRECT) || url.startsWith(REDIRECT + "?");
    }

    /** The authorization code, or null if the address is not the answer to our request. */
    static String code(String redirect, String state) {
        if (!isRedirect(redirect) || redirect.indexOf('?') < 0) return null;
        String code = null;
        boolean same = false;
        for (String pair : redirect.substring(redirect.indexOf('?') + 1).split("&")) {
            int eq = pair.indexOf('=');
            if (eq < 0) continue;
            String name = pair.substring(0, eq);
            String value = decode(pair.substring(eq + 1));
            if (name.equals("code")) code = value;
            if (name.equals("state")) same = value.equals(state);
        }
        return same ? code : null;
    }

    /** Exchanges the code of the login screen. On success the body is the refresh token. */
    static HaClient.Response login(String base, String code, String verifier, int connectMs, int readMs) {
        HaClient.Response r = post(base, "/auth/token", connectMs, readMs,
                form("grant_type", "authorization_code", "code", code, "client_id", CLIENT_ID,
                        "code_verifier", verifier));
        if (!r.ok()) return r;
        String refresh = text(r.body, "refresh_token");
        if (refresh == null) return new HaClient.Response(HaClient.Status.REJECTED, r.code, "");
        return new HaClient.Response(HaClient.Status.OK, r.code, refresh);
    }

    /** On success the body is an access token. A failure here means no command has been sent. */
    static synchronized HaClient.Response accessToken(String base, String refreshToken, int connectMs, int readMs) {
        String key = base + " " + refreshToken;
        if (key.equals(cachedFor) && System.nanoTime() - untilNano < 0 && System.currentTimeMillis() < untilClock) {
            return new HaClient.Response(HaClient.Status.OK, 200, cached);
        }
        HaClient.Response r = post(base, "/auth/token", connectMs, readMs,
                form("grant_type", "refresh_token", "refresh_token", refreshToken, "client_id", CLIENT_ID));
        if (!r.ok()) return r;
        String access = text(r.body, "access_token");
        if (access == null) return new HaClient.Response(HaClient.Status.REJECTED, r.code, "");
        long seconds = number(r.body, "expires_in") - EXPIRY_MARGIN_S;
        cachedFor = seconds > 0 ? key : null;
        cached = access;
        untilNano = System.nanoTime() + seconds * 1_000_000_000L;
        untilClock = System.currentTimeMillis() + seconds * 1000;
        return new HaClient.Response(HaClient.Status.OK, r.code, access);
    }

    /** Drops the access token, so that the next request asks for a new one. */
    static synchronized void forget() { cachedFor = null; }

    /** Revokes the login on the server. */
    static HaClient.Response logout(String base, String refreshToken, int connectMs, int readMs) {
        forget();
        return post(base, "/auth/revoke", connectMs, readMs, form("token", refreshToken));
    }

    private static HaClient.Response post(String base, String path, int connectMs, int readMs, String form) {
        HaClient.Response r = HaClient.send(base + path, "POST", null, form,
                "application/x-www-form-urlencoded", connectMs, readMs, HaClient.SMALL_BODY);
        switch (r.status) {
            // Without an answer to this request the command never left.
            case NO_RESPONSE: return new HaClient.Response(HaClient.Status.NO_CONNECTION, 0, "");
            // 400 and 403 mean the login is not valid any more.
            case NOT_FOUND:
                return new HaClient.Response(r.code == 400 ? HaClient.Status.TOKEN : HaClient.Status.REJECTED, r.code, "");
            case REJECTED:
                return r.code == 403 ? new HaClient.Response(HaClient.Status.TOKEN, r.code, "") : r;
            default: return r;
        }
    }

    private static String form(String... pairs) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < pairs.length; i += 2) {
            if (i > 0) s.append('&');
            s.append(pairs[i]).append('=').append(encode(pairs[i + 1]));
        }
        return s.toString();
    }

    private static String encode(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String decode(String s) {
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (IOException | IllegalArgumentException e) {
            return "";
        }
    }

    /** A plain string field of a token answer; tokens need no JSON escapes. */
    private static String text(String json, String field) {
        Matcher m = Pattern.compile("\"" + field + "\"\\s*:\\s*\"([^\"\\\\]+)\"").matcher(json);
        return m.find() ? m.group(1) : null;
    }

    private static long number(String json, String field) {
        Matcher m = Pattern.compile("\"" + field + "\"\\s*:\\s*([0-9]{1,9})").matcher(json);
        return m.find() ? Long.parseLong(m.group(1)) : 0;
    }

    /** Without padding. java.util.Base64 needs Android 8 and the app runs from Android 7. */
    private static String base64Url(byte[] data) {
        String abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
        StringBuilder s = new StringBuilder();
        int buffer = 0, bits = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 6) {
                bits -= 6;
                s.append(abc.charAt((buffer >> bits) & 63));
            }
        }
        if (bits > 0) s.append(abc.charAt((buffer << (6 - bits)) & 63));
        return s.toString();
    }
}
