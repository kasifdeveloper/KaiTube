package com.kaitube;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * GitHub Releases in-app updater for KaiTube (https://github.com/kasifdeveloper/KaiTube).
 *
 * Features:
 *  - Silent 24-hour startup check (respects auto-check toggle & skipped version)
 *  - Manual check from Settings (bypasses cooldown & skipped tag)
 *  - Optional pre-release channel toggle
 *  - Semantic version comparison + ABI-aware APK asset selection
 *  - Optional SHA-256 verification (via .sha256 asset or inline sha256: in release notes)
 *  - In-app determinate download progress, cancel support, and safe ContentProvider APK install
 */
public final class AppUpdateManager {

    public static final String GITHUB_OWNER = "kasifdeveloper";
    public static final String GITHUB_REPO = "KaiTube";
    public static final String REPO_WEB_URL = "https://github.com/" + GITHUB_OWNER + "/" + GITHUB_REPO;
    public static final String RELEASES_WEB_URL = REPO_WEB_URL + "/releases";
    private static final String API_LATEST_URL =
            "https://api.github.com/repos/" + GITHUB_OWNER + "/" + GITHUB_REPO + "/releases/latest";
    private static final String API_ALL_RELEASES_URL =
            "https://api.github.com/repos/" + GITHUB_OWNER + "/" + GITHUB_REPO + "/releases?per_page=8";

    private static final String PREFS_NAME = "kaitube_update_prefs";
    private static final String KEY_AUTO_CHECK = "auto_check_enabled";
    private static final String KEY_INCLUDE_PRERELEASE = "include_prereleases";
    private static final String KEY_LAST_CHECK_MS = "last_check_ms";
    private static final String KEY_SKIPPED_TAG = "skipped_tag";

    private static final long CHECK_COOLDOWN_MS = 24L * 60L * 60L * 1000L;
    private static final long STALE_APK_AGE_MS = 24L * 60L * 60L * 1000L;
    private static final Pattern SHA256_PATTERN =
            Pattern.compile("(?i)(?:sha[-_]?256\\s*[:=]?\\s*)?([a-f0-9]{64})");

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean CHECK_IN_FLIGHT = new AtomicBoolean(false);
    private static volatile OkHttpClient httpClient;

    private AppUpdateManager() {}

    public static final class ReleaseInfo {
        public final String tagName;
        public final String releaseName;
        public final String changelog;
        public final String htmlUrl;
        public final String apkDownloadUrl;
        public final String apkFileName;
        public final long apkSizeBytes;
        public final String sha256AssetUrl;
        public final String inlineSha256;
        public final boolean prerelease;

        ReleaseInfo(String tagName, String releaseName, String changelog, String htmlUrl,
                    String apkDownloadUrl, String apkFileName, long apkSizeBytes,
                    String sha256AssetUrl, String inlineSha256, boolean prerelease) {
            this.tagName = tagName;
            this.releaseName = releaseName;
            this.changelog = changelog;
            this.htmlUrl = htmlUrl;
            this.apkDownloadUrl = apkDownloadUrl;
            this.apkFileName = apkFileName;
            this.apkSizeBytes = apkSizeBytes;
            this.sha256AssetUrl = sha256AssetUrl;
            this.inlineSha256 = inlineSha256;
            this.prerelease = prerelease;
        }
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isAutoCheckEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_AUTO_CHECK, true);
    }

    public static void setAutoCheckEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_AUTO_CHECK, enabled).apply();
    }

    public static boolean isIncludePrereleases(Context ctx) {
        return prefs(ctx).getBoolean(KEY_INCLUDE_PRERELEASE, false);
    }

    public static void setIncludePrereleases(Context ctx, boolean include) {
        prefs(ctx).edit().putBoolean(KEY_INCLUDE_PRERELEASE, include).apply();
    }

    public static String getInstalledVersionName(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            if (pi != null && pi.versionName != null && !pi.versionName.trim().isEmpty()) {
                return pi.versionName.trim();
            }
        } catch (Throwable ignored) {}
        return "8.35.0";
    }

    public static long getInstalledVersionCode(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            if (pi != null) {
                return pi.getLongVersionCode();
            }
        } catch (Throwable ignored) {}
        return 154L;
    }

    private static OkHttpClient client() {
        OkHttpClient c = httpClient;
        if (c == null) {
            synchronized (AppUpdateManager.class) {
                c = httpClient;
                if (c == null) {
                    c = new OkHttpClient.Builder()
                            .connectTimeout(20, TimeUnit.SECONDS)
                            .readTimeout(45, TimeUnit.SECONDS)
                            .writeTimeout(20, TimeUnit.SECONDS)
                            .followRedirects(true)
                            .followSslRedirects(true)
                            .retryOnConnectionFailure(true)
                            .build();
                    httpClient = c;
                }
            }
        }
        return c;
    }

    /**
     * Silent 24-hour background update check for MainActivity startup.
     * Also cleans up stale downloaded APKs older than 24h.
     */
    public static void checkOnStartup(final Activity act) {
        if (act == null || act.isFinishing() || act.isDestroyed()) return;
        final Context appCtx = act.getApplicationContext();

        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                cleanupStaleApks(appCtx);
            }
        });

        if (!isAutoCheckEnabled(appCtx)) return;
        long now = System.currentTimeMillis();
        long last = prefs(appCtx).getLong(KEY_LAST_CHECK_MS, 0L);
        if (now - last < CHECK_COOLDOWN_MS) return;
        if (!hasNetwork(appCtx)) return;

        runCheck(act, false);
    }

    /**
     * Explicit user-triggered update check from Settings.
     * Bypasses 24h cooldown and skipped-version memory.
     */
    public static void checkManually(final Activity act) {
        if (act == null || act.isFinishing() || act.isDestroyed()) return;
        if (!hasNetwork(act)) {
            Toast.makeText(act, "No internet connection", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(act, "Checking for updates...", Toast.LENGTH_SHORT).show();
        runCheck(act, true);
    }

    private static void runCheck(final Activity act, final boolean manual) {
        if (!CHECK_IN_FLIGHT.compareAndSet(false, true)) {
            if (manual) {
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isAlive(act)) {
                            Toast.makeText(act, "Update check already in progress", Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
            return;
        }

        final Context appCtx = act.getApplicationContext();
        final String currentVer = getInstalledVersionName(appCtx);
        final boolean includePre = isIncludePrereleases(appCtx);

        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    FetchResult res = fetchLatestRelease(currentVer, includePre);
                    if (res.httpCode == 200) {
                        prefs(appCtx).edit().putLong(KEY_LAST_CHECK_MS, System.currentTimeMillis()).apply();
                    }

                    if (res.release == null) {
                        if (manual) {
                            final String msg;
                            final boolean openBrowserHint;
                            if (res.httpCode == 404) {
                                msg = "No releases published yet on GitHub";
                                openBrowserHint = false;
                            } else if (res.httpCode == 403 || res.httpCode == 429) {
                                msg = "GitHub rate limit reached. Opening Releases page...";
                                openBrowserHint = true;
                            } else {
                                msg = "Could not check for updates right now";
                                openBrowserHint = false;
                            }
                            MAIN.post(new Runnable() {
                                @Override
                                public void run() {
                                    if (!isAlive(act)) return;
                                    Toast.makeText(act, msg, Toast.LENGTH_SHORT).show();
                                    if (openBrowserHint) {
                                        openUrl(act, RELEASES_WEB_URL);
                                    }
                                }
                            });
                        }
                        return;
                    }

                    final ReleaseInfo rel = res.release;
                    int cmp = compareVersions(rel.tagName, currentVer);
                    if (cmp <= 0) {
                        if (manual) {
                            MAIN.post(new Runnable() {
                                @Override
                                public void run() {
                                    if (isAlive(act)) {
                                        Toast.makeText(act,
                                                "You're on the latest version (v" + currentVer + ")",
                                                Toast.LENGTH_SHORT).show();
                                    }
                                }
                            });
                        }
                        return;
                    }

                    if (!manual) {
                        String skipped = prefs(appCtx).getString(KEY_SKIPPED_TAG, "");
                        if (rel.tagName.equalsIgnoreCase(skipped)) {
                            return;
                        }
                    }

                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isAlive(act)) {
                                showUpdateSheet(act, rel, currentVer, !manual);
                            }
                        }
                    });
                } catch (Throwable t) {
                    if (manual) {
                        MAIN.post(new Runnable() {
                            @Override
                            public void run() {
                                if (isAlive(act)) {
                                    Toast.makeText(act, "Update check failed. Try again later.", Toast.LENGTH_SHORT).show();
                                }
                            }
                        });
                    }
                } finally {
                    CHECK_IN_FLIGHT.set(false);
                }
            }
        });
    }

    private static final class FetchResult {
        final int httpCode;
        final ReleaseInfo release;

        FetchResult(int httpCode, ReleaseInfo release) {
            this.httpCode = httpCode;
            this.release = release;
        }
    }

    private static FetchResult fetchLatestRelease(String currentVer, boolean includePrereleases) throws IOException {
        String url = includePrereleases ? API_ALL_RELEASES_URL : API_LATEST_URL;
        Request req = new Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "KaiTube/" + currentVer)
                .build();

        try (Response resp = client().newCall(req).execute()) {
            int code = resp.code();
            if (code != 200 || resp.body() == null) {
                return new FetchResult(code, null);
            }
            String json = resp.body().string();
            JSONObject obj = null;
            if (includePrereleases) {
                JSONArray arr = new JSONArray(json);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject cand = arr.optJSONObject(i);
                    if (cand != null && !cand.optBoolean("draft", false)) {
                        obj = cand;
                        break;
                    }
                }
            } else {
                obj = new JSONObject(json);
                if (obj.optBoolean("draft", false)) {
                    obj = null;
                }
            }
            if (obj == null) {
                return new FetchResult(404, null);
            }
            return new FetchResult(200, parseRelease(obj));
        } catch (org.json.JSONException je) {
            return new FetchResult(500, null);
        }
    }

    private static ReleaseInfo parseRelease(JSONObject obj) {
        String tag = obj.optString("tag_name", "").trim();
        String name = obj.optString("name", tag).trim();
        String body = obj.optString("body", "").trim();
        String htmlUrl = obj.optString("html_url", RELEASES_WEB_URL).trim();
        boolean prerelease = obj.optBoolean("prerelease", false);

        JSONArray assets = obj.optJSONArray("assets");
        String bestApkUrl = null;
        String bestApkName = null;
        long bestApkSize = 0L;
        int bestScore = Integer.MIN_VALUE;
        String sha256AssetUrl = null;

        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.optJSONObject(i);
                if (a == null) continue;
                String aName = a.optString("name", "").trim();
                String aUrl = a.optString("browser_download_url", "").trim();
                if (aName.isEmpty() || aUrl.isEmpty()) continue;
                String lower = aName.toLowerCase(Locale.US);

                if (lower.endsWith(".sha256") || lower.endsWith(".sha256.txt")) {
                    if (sha256AssetUrl == null || lower.contains(".apk")) {
                        sha256AssetUrl = aUrl;
                    }
                    continue;
                }
                if (!lower.endsWith(".apk")) continue;

                int score = scoreApkForDevice(lower);
                if (score > bestScore) {
                    bestScore = score;
                    bestApkUrl = aUrl;
                    bestApkName = aName;
                    bestApkSize = a.optLong("size", 0L);
                }
            }
        }

        String inlineSha = extractSha256(body);
        return new ReleaseInfo(tag, name, body, htmlUrl, bestApkUrl, bestApkName,
                bestApkSize, sha256AssetUrl, inlineSha, prerelease);
    }

    private static int scoreApkForDevice(String lowerName) {
        String[] abis = Build.SUPPORTED_ABIS;
        boolean mentionsAnyAbi = lowerName.contains("arm64") || lowerName.contains("armeabi")
                || lowerName.contains("x86_64") || lowerName.contains("x86");
        if (abis != null) {
            for (int i = 0; i < abis.length; i++) {
                String abi = abis[i].toLowerCase(Locale.US);
                if (lowerName.contains(abi)) {
                    return 100 - i * 10;
                }
            }
        }
        if (lowerName.contains("universal")) return 60;
        if (!mentionsAnyAbi) return 50; // universal/standard single APK
        return 0; // mismatched ABI
    }

    private static String extractSha256(String text) {
        if (text == null || text.isEmpty()) return null;
        Matcher m = SHA256_PATTERN.matcher(text);
        if (m.find()) {
            return m.group(1).toLowerCase(Locale.US);
        }
        return null;
    }

    /**
     * Compares two semantic version strings (e.g. "v8.35.0" vs "8.34.5").
     * Returns > 0 if remote > local, 0 if equal, < 0 if remote < local.
     */
    public static int compareVersions(String remote, String local) {
        if (remote == null) remote = "";
        if (local == null) local = "";
        String r = stripPrefix(remote);
        String l = stripPrefix(local);

        String[] rSplit = r.split("-", 2);
        String[] lSplit = l.split("-", 2);

        List<Integer> rNums = parseVersionNums(rSplit[0]);
        List<Integer> lNums = parseVersionNums(lSplit[0]);
        int max = Math.max(rNums.size(), lNums.size());
        for (int i = 0; i < max; i++) {
            int rv = i < rNums.size() ? rNums.get(i) : 0;
            int lv = i < lNums.size() ? lNums.get(i) : 0;
            if (rv != lv) return Integer.compare(rv, lv);
        }

        boolean rPre = rSplit.length > 1 && !rSplit[1].isEmpty();
        boolean lPre = lSplit.length > 1 && !lSplit[1].isEmpty();
        if (!rPre && lPre) return 1;  // stable > prerelease
        if (rPre && !lPre) return -1;
        if (rPre) {
            return rSplit[1].compareToIgnoreCase(lSplit[1]);
        }
        return 0;
    }

    private static String stripPrefix(String v) {
        v = v.trim();
        while (!v.isEmpty() && (v.charAt(0) == 'v' || v.charAt(0) == 'V')) {
            v = v.substring(1);
        }
        return v;
    }

    private static List<Integer> parseVersionNums(String core) {
        List<Integer> out = new ArrayList<>();
        if (core == null || core.isEmpty()) return out;
        String[] parts = core.split("\\.");
        for (String p : parts) {
            String digits = p.replaceAll("[^0-9]", "");
            if (digits.isEmpty()) {
                out.add(0);
            } else {
                try {
                    out.add(Integer.parseInt(digits));
                } catch (NumberFormatException nfe) {
                    out.add(0);
                }
            }
        }
        return out;
    }

    private static void showUpdateSheet(final Activity act, final ReleaseInfo rel,
                                        final String currentVer, final boolean showSkipOption) {
        final String displayTag = rel.tagName.startsWith("v") || rel.tagName.startsWith("V")
                ? rel.tagName : ("v" + rel.tagName);
        String sizePart = rel.apkSizeBytes > 0 ? (" \u00B7 " + UiKit.formatBytes(rel.apkSizeBytes)) : "";
        String sub = "v" + currentVer + "  \u2192  " + displayTag + sizePart
                + (rel.prerelease ? " \u00B7 Pre-release" : "");

        final Call[] activeCall = new Call[1];
        final File[] readyApk = new File[1];
        final AtomicBoolean cancelled = new AtomicBoolean(false);

        final Dialog sheet = UiKit.showBottomSheet(act, "Update Available", sub,
                new UiKit.SheetContentBuilder() {
                    @Override
                    public void build(LinearLayout sheetBody, final Dialog dialog) {
                        // Changelog card
                        String notes = formatChangelog(rel.changelog);
                        LinearLayout notesCard = new LinearLayout(act);
                        notesCard.setOrientation(LinearLayout.VERTICAL);
                        notesCard.setBackground(UiKit.roundedRect(
                                ThemeManager.surface2Color(act), UiKit.dp(act, 14),
                                UiKit.dp(act, 1), ThemeManager.lineColor(act)));
                        notesCard.setPadding(UiKit.dp(act, 14), UiKit.dp(act, 12),
                                UiKit.dp(act, 14), UiKit.dp(act, 12));

                        notesCard.addView(UiKit.label(act, "WHAT'S NEW", 11f,
                                ThemeManager.accent(act), UiKit.fontBold(act)));

                        ScrollView notesScroll = new ScrollView(act);
                        notesScroll.setVerticalScrollBarEnabled(true);
                        TextView notesTv = UiKit.label(act, notes, 13f,
                                ThemeManager.textPrimary(act), UiKit.fontRegular(act));
                        notesTv.setLineSpacing(UiKit.dp(act, 3), 1.0f);
                        notesTv.setPadding(0, UiKit.dp(act, 6), 0, 0);
                        notesScroll.addView(notesTv);

                        LinearLayout.LayoutParams nslp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                        // Cap changelog height so buttons stay visible on smaller phones
                        notesScroll.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                            @Override
                            public void onLayoutChange(View v, int l, int t, int r, int b,
                                                       int ol, int ot, int or, int ob) {
                                int maxH = UiKit.dp(act, 210);
                                if (v.getHeight() > maxH) {
                                    LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
                                    lp.height = maxH;
                                    v.setLayoutParams(lp);
                                }
                            }
                        });
                        notesCard.addView(notesScroll, nslp);

                        LinearLayout.LayoutParams nclp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                        nclp.setMargins(UiKit.dp(act, 8), UiKit.dp(act, 4), UiKit.dp(act, 8), UiKit.dp(act, 12));
                        sheetBody.addView(notesCard, nclp);

                        // Progress box (hidden until download starts)
                        final LinearLayout progBox = new LinearLayout(act);
                        progBox.setOrientation(LinearLayout.VERTICAL);
                        progBox.setVisibility(View.GONE);
                        progBox.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 4),
                                UiKit.dp(act, 10), UiKit.dp(act, 12));

                        final TextView progLabel = UiKit.label(act, "Preparing download...", 12.5f,
                                ThemeManager.textMuted(act), UiKit.fontMedium(act));
                        progBox.addView(progLabel);

                        final ProgressBar progBar = new ProgressBar(
                                act, null, android.R.attr.progressBarStyleHorizontal);
                        progBar.setMax(100);
                        progBar.setIndeterminate(true);
                        progBar.getProgressDrawable().setColorFilter(
                                ThemeManager.accent(act), android.graphics.PorterDuff.Mode.SRC_IN);
                        progBar.getIndeterminateDrawable().setColorFilter(
                                ThemeManager.accent(act), android.graphics.PorterDuff.Mode.SRC_IN);
                        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(act, 8));
                        pblp.topMargin = UiKit.dp(act, 8);
                        progBox.addView(progBar, pblp);
                        sheetBody.addView(progBox);

                        // Primary action button
                        final boolean hasApk = rel.apkDownloadUrl != null && !rel.apkDownloadUrl.isEmpty();
                        final TextView primaryBtn = UiKit.primaryButton(act,
                                hasApk ? "Download & Install" : "Open GitHub Release", null);
                        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(act, 48));
                        blp.setMargins(UiKit.dp(act, 8), 0, UiKit.dp(act, 8), UiKit.dp(act, 10));
                        sheetBody.addView(primaryBtn, blp);

                        // Secondary actions row
                        LinearLayout secRow = new LinearLayout(act);
                        secRow.setOrientation(LinearLayout.HORIZONTAL);
                        secRow.setGravity(Gravity.CENTER);
                        secRow.setPadding(UiKit.dp(act, 8), 0, UiKit.dp(act, 8), UiKit.dp(act, 6));

                        final TextView leftSecondary = UiKit.pillButton(act, "View on GitHub", false);
                        leftSecondary.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                openUrl(act, rel.htmlUrl);
                            }
                        });
                        LinearLayout.LayoutParams lslp = new LinearLayout.LayoutParams(
                                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                        lslp.setMarginEnd(UiKit.dp(act, 6));
                        secRow.addView(leftSecondary, lslp);

                        final TextView rightSecondary = UiKit.pillButton(
                                act, showSkipOption ? "Skip Version" : "Later", false);
                        rightSecondary.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                if (activeCall[0] != null) {
                                    cancelled.set(true);
                                    activeCall[0].cancel();
                                    activeCall[0] = null;
                                    progBox.setVisibility(View.GONE);
                                    primaryBtn.setEnabled(true);
                                    primaryBtn.setAlpha(1f);
                                    primaryBtn.setText("Download & Install");
                                    rightSecondary.setText(showSkipOption ? "Skip Version" : "Later");
                                    Toast.makeText(act, "Download cancelled", Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                if (showSkipOption) {
                                    prefs(act).edit().putString(KEY_SKIPPED_TAG, rel.tagName).apply();
                                    Toast.makeText(act, "Skipped " + displayTag, Toast.LENGTH_SHORT).show();
                                }
                                dialog.dismiss();
                            }
                        });
                        LinearLayout.LayoutParams rslp = new LinearLayout.LayoutParams(
                                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                        rslp.setMarginStart(UiKit.dp(act, 6));
                        secRow.addView(rightSecondary, rslp);
                        sheetBody.addView(secRow);

                        primaryBtn.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                if (!hasApk) {
                                    openUrl(act, rel.htmlUrl);
                                    dialog.dismiss();
                                    return;
                                }
                                if (readyApk[0] != null && readyApk[0].exists()) {
                                    launchInstaller(act, readyApk[0], dialog);
                                    return;
                                }
                                cancelled.set(false);
                                primaryBtn.setEnabled(false);
                                primaryBtn.setAlpha(0.6f);
                                primaryBtn.setText("Downloading...");
                                rightSecondary.setText("Cancel");
                                progBox.setVisibility(View.VISIBLE);
                                progBar.setIndeterminate(true);
                                progLabel.setText("Connecting to GitHub...");

                                downloadApkAndInstall(act, rel, currentVer, activeCall, cancelled,
                                        new DownloadCallbacks() {
                                            @Override
                                            public void onProgress(final long downloaded, final long total) {
                                                MAIN.post(new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        if (!isAlive(act) || !dialog.isShowing()) return;
                                                        if (total > 0) {
                                                            int pct = (int) Math.min(100, (downloaded * 100L) / total);
                                                            progBar.setIndeterminate(false);
                                                            progBar.setProgress(pct);
                                                            progLabel.setText("Downloading... " + pct + "% ("
                                                                    + UiKit.formatBytes(downloaded) + " / "
                                                                    + UiKit.formatBytes(total) + ")");
                                                        } else {
                                                            progBar.setIndeterminate(true);
                                                            progLabel.setText("Downloading... "
                                                                    + UiKit.formatBytes(downloaded));
                                                        }
                                                    }
                                                });
                                            }

                                            @Override
                                            public void onVerifying() {
                                                MAIN.post(new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        if (!isAlive(act) || !dialog.isShowing()) return;
                                                        progBar.setIndeterminate(true);
                                                        progLabel.setText("Verifying package integrity...");
                                                    }
                                                });
                                            }

                                            @Override
                                            public void onSuccess(final File apkFile) {
                                                MAIN.post(new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        activeCall[0] = null;
                                                        readyApk[0] = apkFile;
                                                        if (!isAlive(act)) return;
                                                        progBar.setIndeterminate(false);
                                                        progBar.setProgress(100);
                                                        progLabel.setText("Download complete");
                                                        primaryBtn.setEnabled(true);
                                                        primaryBtn.setAlpha(1f);
                                                        primaryBtn.setText("Install Now");
                                                        rightSecondary.setText("Close");
                                                        launchInstaller(act, apkFile, dialog);
                                                    }
                                                });
                                            }

                                            @Override
                                            public void onFailure(final String reason) {
                                                MAIN.post(new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        activeCall[0] = null;
                                                        if (!isAlive(act) || !dialog.isShowing()) return;
                                                        if (!cancelled.get()) {
                                                            progLabel.setText(reason);
                                                            progBar.setIndeterminate(false);
                                                            progBar.setProgress(0);
                                                            Toast.makeText(act, reason, Toast.LENGTH_SHORT).show();
                                                        }
                                                        primaryBtn.setEnabled(true);
                                                        primaryBtn.setAlpha(1f);
                                                        primaryBtn.setText("Retry Download");
                                                        rightSecondary.setText(showSkipOption ? "Skip Version" : "Later");
                                                    }
                                                });
                                            }
                                        });
                            }
                        });
                    }
                });

        if (sheet != null) {
            sheet.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
                @Override
                public void onDismiss(android.content.DialogInterface d) {
                    if (activeCall[0] != null) {
                        cancelled.set(true);
                        activeCall[0].cancel();
                        activeCall[0] = null;
                    }
                }
            });
        }
    }

    private interface DownloadCallbacks {
        void onProgress(long downloaded, long total);
        void onVerifying();
        void onSuccess(File apkFile);
        void onFailure(String reason);
    }

    private static void downloadApkAndInstall(final Activity act, final ReleaseInfo rel,
                                              final String currentVer, final Call[] activeCall,
                                              final AtomicBoolean cancelled,
                                              final DownloadCallbacks cb) {
        final Context appCtx = act.getApplicationContext();
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                File dir = ApkUpdateProvider.getUpdatesDir(appCtx);
                String safeTag = rel.tagName.replaceAll("[^a-zA-Z0-9._-]", "_");
                File finalFile = new File(dir, "KaiTube-" + safeTag + ".apk");
                File partFile = new File(dir, "KaiTube-" + safeTag + ".apk.part");

                try {
                    if (partFile.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        partFile.delete();
                    }

                    Request req = new Request.Builder()
                            .url(rel.apkDownloadUrl)
                            .header("User-Agent", "KaiTube/" + currentVer)
                            .build();
                    Call call = client().newCall(req);
                    activeCall[0] = call;

                    try (Response resp = call.execute()) {
                        if (!resp.isSuccessful() || resp.body() == null) {
                            cb.onFailure("Download failed (HTTP " + resp.code() + ")");
                            return;
                        }
                        ResponseBody body = resp.body();
                        long total = body.contentLength();
                        if (total <= 0) total = rel.apkSizeBytes;

                        long downloaded = 0L;
                        long lastNotify = 0L;
                        byte[] buf = new byte[16384];
                        try (InputStream is = body.byteStream();
                             FileOutputStream fos = new FileOutputStream(partFile)) {
                            int n;
                            while ((n = is.read(buf)) != -1) {
                                if (cancelled.get()) {
                                    //noinspection ResultOfMethodCallIgnored
                                    partFile.delete();
                                    return;
                                }
                                fos.write(buf, 0, n);
                                downloaded += n;
                                long now = System.currentTimeMillis();
                                if (now - lastNotify >= 120L || (total > 0 && downloaded >= total)) {
                                    lastNotify = now;
                                    cb.onProgress(downloaded, total);
                                }
                            }
                            fos.flush();
                        }
                    }

                    if (cancelled.get()) {
                        //noinspection ResultOfMethodCallIgnored
                        partFile.delete();
                        return;
                    }

                    // Verify SHA-256 if release provides one (via .sha256 asset or release notes)
                    String expectedSha = rel.inlineSha256;
                    if (expectedSha == null && rel.sha256AssetUrl != null) {
                        expectedSha = fetchRemoteSha256(rel.sha256AssetUrl, currentVer);
                    }
                    if (expectedSha != null && expectedSha.length() == 64) {
                        cb.onVerifying();
                        String actualSha = computeSha256(partFile);
                        if (actualSha == null || !expectedSha.equalsIgnoreCase(actualSha)) {
                            //noinspection ResultOfMethodCallIgnored
                            partFile.delete();
                            cb.onFailure("Integrity check (SHA-256) failed");
                            return;
                        }
                    }

                    if (finalFile.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        finalFile.delete();
                    }
                    if (!partFile.renameTo(finalFile)) {
                        cb.onFailure("Could not save downloaded APK");
                        return;
                    }

                    cb.onSuccess(finalFile);
                } catch (Throwable t) {
                    //noinspection ResultOfMethodCallIgnored
                    partFile.delete();
                    if (!cancelled.get()) {
                        cb.onFailure("Download interrupted. Tap Retry or view on GitHub.");
                    }
                }
            }
        });
    }

    private static String fetchRemoteSha256(String shaUrl, String currentVer) {
        try {
            Request req = new Request.Builder()
                    .url(shaUrl)
                    .header("User-Agent", "KaiTube/" + currentVer)
                    .build();
            try (Response resp = client().newCall(req).execute()) {
                if (resp.isSuccessful() && resp.body() != null) {
                    return extractSha256(resp.body().string());
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static String computeSha256(File file) {
        try (InputStream is = new FileInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) != -1) {
                md.update(buf, 0, n);
            }
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(64);
            for (byte b : digest) {
                sb.append(String.format(Locale.US, "%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    private static void launchInstaller(Activity act, File apkFile, Dialog sheet) {
        try {
            if (!act.getPackageManager().canRequestPackageInstalls()) {
                Toast.makeText(act,
                        "Allow 'Install unknown apps' for KaiTube, then tap Install Now",
                        Toast.LENGTH_LONG).show();
                Intent permIntent = new Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + act.getPackageName()));
                act.startActivity(permIntent);
                return;
            }

            Uri apkUri = ApkUpdateProvider.getUriForApk(apkFile);
            Intent install = new Intent(Intent.ACTION_VIEW);
            install.setDataAndType(apkUri, "application/vnd.android.package-archive");
            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            act.startActivity(install);
            if (sheet != null && sheet.isShowing()) {
                sheet.dismiss();
            }
        } catch (Throwable t) {
            Toast.makeText(act, "Could not launch installer. Try opening GitHub Release.", Toast.LENGTH_LONG).show();
        }
    }

    private static void cleanupStaleApks(Context ctx) {
        try {
            File dir = ApkUpdateProvider.getUpdatesDir(ctx);
            File[] files = dir.listFiles();
            if (files == null) return;
            long cutoff = System.currentTimeMillis() - STALE_APK_AGE_MS;
            for (File f : files) {
                if (f.isFile() && f.lastModified() < cutoff) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
        } catch (Throwable ignored) {}
    }

    private static String formatChangelog(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "Bug fixes and performance improvements.";
        }
        String[] lines = raw.replace("\r\n", "\n").split("\n");
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') {
                    sb.append("\n");
                }
                continue;
            }
            // Strip basic markdown formatting for crisp native readability
            trimmed = trimmed.replaceAll("^#{1,6}\\s+", "");
            if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
                trimmed = "\u2022 " + trimmed.substring(2).trim();
            }
            trimmed = trimmed.replace("**", "").replace("__", "").replace("`", "");
            if (sb.length() > 0) sb.append("\n");
            sb.append(trimmed);
        }
        String cleaned = sb.toString().trim();
        return cleaned.isEmpty() ? "Bug fixes and performance improvements." : cleaned;
    }

    public static void openUrl(Context ctx, String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(ctx, url, Toast.LENGTH_LONG).show();
        }
    }

    private static boolean hasNetwork(Context ctx) {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            Network net = cm.getActiveNetwork();
            if (net == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Throwable t) {
            return true;
        }
    }

    private static boolean isAlive(Activity act) {
        return act != null && !act.isFinishing() && !act.isDestroyed();
    }
}
