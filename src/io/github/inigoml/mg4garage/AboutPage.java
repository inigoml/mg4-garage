package io.github.inigoml.mg4garage;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.io.OutputStream;

/**
 * The About tab: which version this is, and updating it from GitHub. The APK is handed to Android's
 * installer, which asks the driver and only accepts it if it is signed with the same key.
 */
final class AboutPage {
    /** Action of the intent with which the installer reports back to Settings. */
    static final String INSTALL_STATUS = "io.github.inigoml.mg4garage.INSTALL_STATUS";

    private static final int MAX_APK_SIZE = 20_000_000;
    private static final int TIMEOUT_MS = 10_000;

    private final Activity activity;
    private final String version;
    private TextView status;
    private Button check, install;
    /** Newest version found on GitHub, or null. */
    private String available;
    private boolean checked, busy;

    AboutPage(Activity activity) {
        this.activity = activity;
        String v = "?";
        try {
            v = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            // cannot happen: it is this very app
        }
        version = v;
    }

    /** Fills the two cards of the tab: what the app is, and updating it. */
    void build(LinearLayout info, LinearLayout updates) {
        int m = Ui.dp(activity, 12);

        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.mipmap.icon);
        info.addView(icon, new LinearLayout.LayoutParams(Ui.dp(activity, 72), Ui.dp(activity, 72)));
        info.addView(Ui.text(activity, activity.getString(R.string.app_name), 28, Ui.colors.text));
        info.addView(Ui.text(activity, activity.getString(R.string.version_label, version), 20, Ui.colors.text));
        TextView where = Ui.text(activity, Update.REPOSITORY.substring("https://".length()), 18, Ui.colors.muted);
        where.setPadding(0, m, 0, 0);
        info.addView(where);
        info.addView(Ui.text(activity, activity.getString(R.string.about_license), 16, Ui.colors.muted));

        status = Ui.text(activity, "", 22, Ui.colors.muted);
        status.setGravity(Gravity.CENTER_HORIZONTAL);
        status.setPadding(0, m, 0, m);
        updates.addView(status, new LinearLayout.LayoutParams(-1, -2));
        install = Ui.button(activity, activity.getString(R.string.update_install), Ui.colors.text, 20,
                v -> downloadAndInstall());
        install.setVisibility(View.GONE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = m;
        updates.addView(install, p);
        check = Ui.button(activity, activity.getString(R.string.check_updates), Ui.colors.neutral, 20,
                v -> check());
        updates.addView(check, new LinearLayout.LayoutParams(-1, -2));
    }

    /** The first time the tab is looked at, it checks by itself. */
    void shown() {
        if (!checked) check();
    }

    private void check() {
        if (busy) return;
        checked = true;
        working(true);
        install.setVisibility(View.GONE);
        say(activity.getString(R.string.checking_updates), Ui.colors.muted);
        new Thread(() -> {
            String found = null;
            try {
                found = Update.latest(Update.REPOSITORY, TIMEOUT_MS, TIMEOUT_MS);
            } catch (IOException e) {
                // reported below
            }
            String latest = found;
            activity.runOnUiThread(() -> {
                if (activity.isDestroyed()) return;
                working(false);
                if (latest == null) {
                    say(activity.getString(R.string.update_check_failed), Ui.colors.errorText);
                } else if (Update.newer(latest, version)) {
                    available = latest;
                    install.setVisibility(View.VISIBLE);
                    say(activity.getString(R.string.update_available, latest), Ui.colors.text);
                } else {
                    say(activity.getString(R.string.up_to_date), Ui.colors.okText);
                }
            });
        }).start();
    }

    private void downloadAndInstall() {
        if (busy || available == null) return;
        working(true);
        say(activity.getString(R.string.downloading), Ui.colors.muted);
        String url = Update.apkUrl(Update.REPOSITORY, available);
        new Thread(() -> {
            int failure = 0;
            String reason = "";
            try {
                byte[] apk = Update.download(url, MAX_APK_SIZE, TIMEOUT_MS, TIMEOUT_MS);
                try {
                    install(apk);
                } catch (IOException | SecurityException e) {
                    failure = R.string.install_failed;
                    reason = String.valueOf(e.getMessage());
                }
            } catch (IOException e) {
                failure = R.string.update_failed;
            }
            int message = failure;
            String why = reason;
            activity.runOnUiThread(() -> {
                if (activity.isDestroyed() || message == 0) return;
                working(false);
                say(activity.getString(message, why), Ui.colors.errorText);
            });
        }).start();
    }

    private void install(byte[] apk) throws IOException {
        PackageInstaller installer = activity.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        // Nothing but an update of this app is accepted.
        params.setAppPackageName(activity.getPackageName());
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (OutputStream out = session.openWrite("apk", 0, apk.length)) {
                out.write(apk);
                session.fsync(out);
            }
            Intent back = new Intent(activity, activity.getClass()).setAction(INSTALL_STATUS)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            session.commit(PendingIntent.getActivity(activity, id, back, PendingIntent.FLAG_UPDATE_CURRENT)
                    .getIntentSender());
        }
    }

    /** What the installer says; when it succeeds Android closes the app, so nothing arrives. */
    void installStatus(Intent i) {
        int result = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (result == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // Android's own confirmation; it also offers to allow installs from this app.
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            working(false);
            say(activity.getString(R.string.update_available, String.valueOf(available)), Ui.colors.text);
            if (confirm != null) activity.startActivity(confirm);
            return;
        }
        working(false);
        if (result == PackageInstaller.STATUS_FAILURE_ABORTED) {
            say(activity.getString(R.string.install_cancelled), Ui.colors.muted);
        } else if (result != PackageInstaller.STATUS_SUCCESS) {
            String why = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            say(activity.getString(R.string.install_failed, why == null ? String.valueOf(result) : why),
                    Ui.colors.errorText);
        }
    }

    private void working(boolean on) {
        busy = on;
        check.setEnabled(!on);
        install.setEnabled(!on);
        check.setAlpha(on ? 0.5f : 1);
        install.setAlpha(on ? 0.5f : 1);
    }

    private void say(String text, int color) {
        status.setText(text);
        status.setTextColor(color);
    }
}
