package io.github.inigoml.mg4garage;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Bundle;
import android.view.Gravity;
import android.webkit.CookieManager;
import android.webkit.SslErrorHandler;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The login page of the user's Home Assistant. The password is typed there and the app never sees it: it
 * only takes the code of the answer and exchanges it for a refresh token.
 */
public final class LoginActivity extends Activity {
    static final String EXTRA_URL = "url";
    static final int RESULT_FAILED = RESULT_FIRST_USER;

    private String base;
    private final String state = HaAuth.secret();
    private final String verifier = HaAuth.secret();
    private WebView web;
    private boolean answered;

    @Override
    protected void attachBaseContext(Context c) {
        super.attachBaseContext(Texts.wrap(c));
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        setTheme(Ui.applyTheme(this, false));
        super.onCreate(b);
        base = getIntent().getStringExtra(EXTRA_URL);
        int m = Ui.dp(this, 8);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(m, m, m, m);
        bar.addView(Ui.button(this, getString(R.string.back), Ui.colors.neutral, 18, v -> finish()));
        // The address stays in sight: it is where the password goes.
        TextView address = Ui.text(this, base, 16, Ui.colors.muted);
        address.setPadding(m * 2, 0, 0, 0);
        bar.addView(address);
        root.addView(bar);

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        web.setWebViewClient(new Client());
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        web.loadUrl(HaAuth.authorizeUrl(base, state, HaAuth.challenge(verifier)));
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        // Nothing of the web session is kept: the app only needs its own token.
        CookieManager.getInstance().removeAllCookies(null);
        WebStorage.getInstance().deleteAllData();
        super.onDestroy();
    }

    /** True if the address must not be loaded. */
    private boolean take(String address) {
        if (HaAuth.isRedirect(address)) {
            if (!answered) exchange(address);
            return true;
        }
        return !sameServer(address);
    }

    private boolean sameServer(String address) {
        Uri a = Uri.parse(address), b = Uri.parse(base);
        return "https".equalsIgnoreCase(a.getScheme()) && a.getHost() != null
                && a.getHost().equalsIgnoreCase(b.getHost()) && port(a) == port(b);
    }

    private static int port(Uri u) { return u.getPort() < 0 ? 443 : u.getPort(); }

    private void exchange(String redirect) {
        answered = true;
        String code = HaAuth.code(redirect, state);
        if (code == null) {
            fail();
            return;
        }
        new Thread(() -> {
            HaClient.Response r = HaAuth.login(base, code, verifier, 8_000, 15_000);
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                if (!r.ok()) {
                    fail();
                    return;
                }
                AppSettings a = AppSettings.load(this);
                a.changeUrl(base);
                a.token = "";
                a.refreshToken = r.body;
                a.save(this);
                setResult(RESULT_OK);
                finish();
            });
        }).start();
    }

    private void fail() {
        setResult(RESULT_FAILED);
        finish();
    }

    private final class Client extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            return take(r.getUrl().toString());
        }

        @Override
        public void onPageStarted(WebView v, String address, Bitmap icon) {
            // Some versions do not ask before following a redirection made by the page.
            if (HaAuth.isRedirect(address)) {
                v.stopLoading();
                take(address);
            }
        }

        @Override
        public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError error) {
            if (r.isForMainFrame() && !answered) fail();
        }

        @Override
        public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse response) {
            if (r.isForMainFrame() && !answered) fail();
        }

        @Override
        public void onReceivedSslError(WebView v, SslErrorHandler handler, SslError error) {
            handler.cancel(); // never go on with a certificate that does not check out
            if (error.getUrl().startsWith(base + "/auth/")) fail();
        }
    }
}
