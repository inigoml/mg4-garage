package io.github.inigoml.mg4garage;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Looks for a newer release on GitHub and downloads its APK. No Android dependencies.
 *
 * <p>The version comes from where the "latest release" page redirects to, and the APK is named after
 * it, so no API, account or token is needed. A release must be tagged vX.Y and carry mg4-garage-X.Y.apk.
 */
final class Update {
    static final String REPOSITORY = "https://github.com/inigoml/mg4-garage";

    private static final Pattern TAG = Pattern.compile("/releases/tag/v([0-9]{1,6}(\\.[0-9]{1,6})*)$");

    private Update() {}

    /** Version in the address of a release page, or null if it is not one. */
    static String version(String location) {
        if (location == null) return null;
        Matcher m = TAG.matcher(location);
        return m.find() ? m.group(1) : null;
    }

    /** Whether one version such as "2.10" comes after another such as "2.9". */
    static boolean newer(String latest, String current) {
        String[] a = latest.split("\\."), b = current.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? Integer.parseInt(a[i]) : 0;
            int y = i < b.length ? Integer.parseInt(b[i]) : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    static String apkUrl(String repository, String version) {
        return repository + "/releases/download/v" + version + "/mg4-garage-" + version + ".apk";
    }

    /** Version of the latest stable release; fails if it cannot be known. */
    static String latest(String repository, int connectMs, int readMs) throws IOException {
        HttpURLConnection c = open(repository + "/releases/latest", connectMs, readMs);
        try {
            c.setInstanceFollowRedirects(false);
            String found = version(c.getHeaderField("Location"));
            if (found == null) throw new IOException("No release: " + c.getResponseCode());
            return found;
        } finally {
            c.disconnect();
        }
    }

    /** The whole file, or an error: never part of it. */
    static byte[] download(String url, int maxBytes, int connectMs, int readMs) throws IOException {
        // Redirects are followed, but never from https to http.
        HttpURLConnection c = open(url, connectMs, readMs);
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            long expected = c.getContentLengthLong();
            if (expected > maxBytes) throw new IOException("Too big");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] b = new byte[16_384];
                int n;
                while ((n = in.read(b)) > 0) {
                    out.write(b, 0, n);
                    if (out.size() > maxBytes) throw new IOException("Too big");
                }
            }
            if (expected >= 0 && out.size() != expected) throw new IOException("Cut short");
            return out.toByteArray();
        } finally {
            c.disconnect();
        }
    }

    private static HttpURLConnection open(String url, int connectMs, int readMs) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(connectMs);
        c.setReadTimeout(readMs);
        return c;
    }
}
