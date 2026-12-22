package com.davidomke.duocycle;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Self-update from GitHub Releases (v0.3.6). The app checks the latest
 * release of OWNER/duocycle, and if its tag is newer than the running
 * build, offers to download the APK asset and hand it to the system
 * installer (PackageInstaller session — no FileProvider needed).
 * Android still asks the user to confirm the install, and once to
 * allow DuoCycle to install updates.
 *
 * PUBLISHING: set OWNER below to the GitHub username that owns the
 * duocycle repo and rebuild — that is the only change. Until then
 * OWNER is the literal placeholder and update checks explain that
 * updates are not configured yet instead of hitting the network.
 * The same releases also work with Obtainium.
 */
public final class UpdateChecker {
    /** GitHub username owning the duocycle repo. Set at publish time. */
    static final String OWNER = "davidomke";
    static final String REPO = "duocycle";

    private static final long AUTO_CHECK_INTERVAL_MS = 24L * 3600000L;

    private UpdateChecker() {}

    public static boolean configured() {
        return !"OWNER".equals(OWNER);
    }

    public static String releasesUrl() {
        return "https://github.com/" + OWNER + "/" + REPO + "/releases";
    }

    private static final class Release {
        String tag, name, notes, apkUrl;
        long apkSize;
    }

    private interface Callback {
        void onResult(Release release, String error);
    }

    /** Manual check from the Updates card: always reports an outcome. */
    public static void checkManually(final Activity activity) {
        if (!configured()) {
            new AlertDialog.Builder(activity)
                    .setTitle("Updates not configured yet")
                    .setMessage("This build doesn't know where to look for "
                            + "updates yet. Once DuoCycle is published on "
                            + "GitHub, new versions will appear here and "
                            + "install with one tap.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        Toast.makeText(activity, "Checking for updates…", Toast.LENGTH_SHORT).show();
        fetchLatest(activity, new Callback() {
            @Override public void onResult(Release r, String error) {
                if (activity.isFinishing()) return;
                if (error != null) {
                    Toast.makeText(activity, "Update check failed: " + error,
                            Toast.LENGTH_LONG).show();
                } else if (r == null) {
                    Toast.makeText(activity, "You're up to date ("
                            + BuildInfo.VERSION + ", build " + BuildInfo.STAMP + ")",
                            Toast.LENGTH_LONG).show();
                } else {
                    offerUpdate(activity, r);
                }
            }
        });
    }

    /** Silent auto-check on app open, at most once a day. */
    public static void maybeAutoCheck(final Activity activity) {
        if (!configured()) return;
        long last = Store.prefs(activity).getLong("lastUpdateCheck", 0L);
        if (System.currentTimeMillis() - last < AUTO_CHECK_INTERVAL_MS) return;
        fetchLatest(activity, new Callback() {
            @Override public void onResult(Release r, String error) {
                if (r != null && !activity.isFinishing()) offerUpdate(activity, r);
            }
        });
    }

    private static void fetchLatest(final Context ctx, final Callback cb) {
        Store.prefs(ctx).edit()
                .putLong("lastUpdateCheck", System.currentTimeMillis()).apply();
        final Handler ui = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            @Override public void run() {
                Release found = null;
                String error = null;
                try {
                    String api = "https://api.github.com/repos/" + OWNER + "/" + REPO
                            + "/releases/latest";
                    HttpURLConnection conn = (HttpURLConnection) new URL(api).openConnection();
                    conn.setConnectTimeout(10000);
                    conn.setReadTimeout(15000);
                    conn.setRequestProperty("Accept", "application/vnd.github+json");
                    conn.setRequestProperty("User-Agent", "DuoCycle/" + BuildInfo.VERSION);
                    int code = conn.getResponseCode();
                    if (code != 200) throw new Exception("GitHub replied " + code);
                    StringBuilder sb = new StringBuilder();
                    BufferedReader br = new BufferedReader(
                            new InputStreamReader(conn.getInputStream(), "UTF-8"));
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                    br.close();
                    JSONObject json = new JSONObject(sb.toString());
                    String tag = json.optString("tag_name", "");
                    Store.log(ctx, "update check: latest tag=" + tag
                            + " current=" + BuildInfo.VERSION + "-" + BuildInfo.STAMP);
                    if (UpdatePolicy.isNewer(tag, BuildInfo.VERSION, BuildInfo.STAMP)) {
                        Release r = new Release();
                        r.tag = tag;
                        r.name = json.optString("name", tag);
                        r.notes = json.optString("body", "");
                        JSONArray assets = json.optJSONArray("assets");
                        if (assets != null) {
                            for (int i = 0; i < assets.length(); i++) {
                                JSONObject a = assets.getJSONObject(i);
                                if (a.optString("name", "").toLowerCase().endsWith(".apk")) {
                                    r.apkUrl = a.optString("browser_download_url", "");
                                    r.apkSize = a.optLong("size", 0L);
                                    break;
                                }
                            }
                        }
                        if (r.apkUrl == null || r.apkUrl.isEmpty()) {
                            error = "release " + tag + " has no APK attached";
                        } else {
                            found = r;
                        }
                    }
                } catch (Exception e) {
                    error = e.getMessage() == null ? e.toString() : e.getMessage();
                    Store.log(ctx, "update check failed: " + e);
                }
                final Release f = found;
                final String err = error;
                ui.post(new Runnable() {
                    @Override public void run() { cb.onResult(f, err); }
                });
            }
        }).start();
    }

    private static void offerUpdate(final Activity activity, final Release r) {
        String notes = r.notes == null ? "" : r.notes.trim();
        if (notes.length() > 600) notes = notes.substring(0, 600) + "…";
        new AlertDialog.Builder(activity)
                .setTitle("Update available: " + r.tag)
                .setMessage((notes.isEmpty() ? "A newer DuoCycle is ready." : notes)
                        + "\n\nYour settings, folder and widgets carry over.")
                .setPositiveButton("Download & install", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        downloadAndInstall(activity, r);
                    }
                })
                .setNegativeButton("Later", null)
                .show();
    }

    private static void downloadAndInstall(final Activity activity, final Release r) {
        if (Build.VERSION.SDK_INT >= 26
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(activity,
                    "Allow DuoCycle to install updates, then tap Check again",
                    Toast.LENGTH_LONG).show();
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + activity.getPackageName()));
                activity.startActivity(i);
            } catch (Exception e) {
                Store.log(activity, "install-permission settings failed: " + e);
            }
            return;
        }
        final ProgressDialog progress = new ProgressDialog(activity);
        progress.setTitle("Downloading " + r.tag);
        progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        progress.setCancelable(false);
        progress.show();
        final Handler ui = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            @Override public void run() {
                String error = null;
                File apk = null;
                try {
                    File dir = new File(activity.getCacheDir(), "updates");
                    if (!dir.exists()) dir.mkdirs();
                    apk = new File(dir, "DuoCycle-" + r.tag + ".apk");
                    HttpURLConnection conn = (HttpURLConnection)
                            new URL(r.apkUrl).openConnection();
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(30000);
                    conn.setRequestProperty("User-Agent", "DuoCycle/" + BuildInfo.VERSION);
                    conn.setInstanceFollowRedirects(true);
                    if (conn.getResponseCode() != 200) {
                        throw new Exception("download replied " + conn.getResponseCode());
                    }
                    long total = r.apkSize > 0 ? r.apkSize : conn.getContentLength();
                    InputStream in = conn.getInputStream();
                    FileOutputStream out = new FileOutputStream(apk);
                    byte[] buf = new byte[65536];
                    long done = 0;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        done += n;
                        if (total > 0) {
                            final int pct = (int) (done * 100 / total);
                            ui.post(new Runnable() {
                                @Override public void run() { progress.setProgress(pct); }
                            });
                        }
                    }
                    out.close();
                    in.close();
                    if (r.apkSize > 0 && apk.length() != r.apkSize) {
                        throw new Exception("download incomplete (" + apk.length()
                                + " of " + r.apkSize + " bytes)");
                    }
                    Store.log(activity, "update downloaded: " + apk.getName()
                            + " " + apk.length() + " bytes");
                } catch (Exception e) {
                    error = e.getMessage() == null ? e.toString() : e.getMessage();
                    Store.log(activity, "update download failed: " + e);
                }
                final String err = error;
                final File file = apk;
                ui.post(new Runnable() {
                    @Override public void run() {
                        progress.dismiss();
                        if (err != null) {
                            Toast.makeText(activity, "Update failed: " + err,
                                    Toast.LENGTH_LONG).show();
                        } else {
                            install(activity, file);
                        }
                    }
                });
            }
        }).start();
    }

    /** Hand the downloaded APK to the system installer session. */
    private static void install(Activity activity, File apk) {
        try {
            PackageInstaller installer = activity.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(activity.getPackageName());
            int sessionId = installer.createSession(params);
            PackageInstaller.Session session = installer.openSession(sessionId);
            OutputStream out = session.openWrite("duocycle-update", 0, apk.length());
            InputStream in = new FileInputStream(apk);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            session.fsync(out);
            out.close();
            in.close();
            Intent status = new Intent(activity, UpdateInstallReceiver.class);
            status.setAction(UpdateInstallReceiver.ACTION_INSTALL_STATUS);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent pi = PendingIntent.getBroadcast(activity, sessionId, status, flags);
            session.commit(pi.getIntentSender());
            session.close();
            Store.log(activity, "update install session committed: " + apk.getName());
        } catch (Exception e) {
            Store.log(activity, "update install failed: " + e);
            Toast.makeText(activity, "Install failed: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }
}
