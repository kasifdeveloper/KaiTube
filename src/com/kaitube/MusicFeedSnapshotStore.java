package com.kaitube;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Smart Play-Gated Persistent Feed Snapshot Store for KaiTube Music.
 *
 * Behavior:
 *  - When the user opens the app, closes it WITHOUT playing any song, and reopens it:
 *    Home & Explore restore instantaneously (0ms, zero network calls) from the exact disk snapshot.
 *  - Only when the user actually plays at least one song (or changes Mood/Language/Taste in Settings,
 *    or manually pulls to refresh) does the next app open fetch fresh recommendations and update the snapshot.
 */
public final class MusicFeedSnapshotStore {

    private static final String PREFS = "kaitube_music_snapshot_prefs";
    private static final String KEY_HOME_PLAYED = "played_since_home_refresh";
    private static final String KEY_EXPLORE_PLAYED = "played_since_explore_refresh";
    private static final String KEY_TASTE_VER = "taste_version";
    private static final String KEY_HOME_TASTE_VER = "home_taste_version";
    private static final String KEY_EXPLORE_TASTE_VER = "explore_taste_version";

    private static final String FILE_HOME = "music_home_snapshot_v1.json";
    private static final String FILE_EXPLORE = "music_explore_snapshot_v1.json";

    private MusicFeedSnapshotStore() {}

    public static final class HomeSnapshot {
        public final MusicModels.HomeFeed feed = new MusicModels.HomeFeed();
        public final List<MusicModels.Track> smartPicks = new ArrayList<>();
        public final List<MusicModels.CollectionItem> dailyMixes = new ArrayList<>();
    }

    public static final class ExploreSnapshot {
        public final List<MusicModels.Track> trendingSongs = new ArrayList<>();
        public final List<MusicModels.Track> videoCharts = new ArrayList<>();
        public final List<MusicModels.Track> vibeDiscovery = new ArrayList<>();
        public final MusicModels.HomeFeed explore = new MusicModels.HomeFeed();
        public final List<MusicModels.MoodSection> moods = new ArrayList<>();
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

/**
     * Called whenever a song is actually played. Unlocks automatic refresh on the next app open.
 */
    public static void markSongPlayed(Context ctx) {
        if (ctx == null) return;
        prefs(ctx).edit()
                .putBoolean(KEY_HOME_PLAYED, true)
                .putBoolean(KEY_EXPLORE_PLAYED, true)
                .apply();
    }

/**
     * Called whenever user changes Mood, Language, or Taste preferences in Settings.
 */
    public static void markTasteChanged(Context ctx) {
        if (ctx == null) return;
        SharedPreferences sp = prefs(ctx);
        int next = sp.getInt(KEY_TASTE_VER, 1) + 1;
        sp.edit().putInt(KEY_TASTE_VER, next).apply();
    }

    public static boolean shouldRefreshHome(Context ctx) {
        if (ctx == null) return true;
        File f = new File(ctx.getApplicationContext().getFilesDir(), FILE_HOME);
        if (!f.exists() || f.length() < 16) return true;
        SharedPreferences sp = prefs(ctx);
        if (sp.getBoolean(KEY_HOME_PLAYED, true)) return true;
        return sp.getInt(KEY_TASTE_VER, 1) != sp.getInt(KEY_HOME_TASTE_VER, -1);
    }

    public static boolean shouldRefreshExplore(Context ctx) {
        if (ctx == null) return true;
        File f = new File(ctx.getApplicationContext().getFilesDir(), FILE_EXPLORE);
        if (!f.exists() || f.length() < 16) return true;
        SharedPreferences sp = prefs(ctx);
        if (sp.getBoolean(KEY_EXPLORE_PLAYED, true)) return true;
        return sp.getInt(KEY_TASTE_VER, 1) != sp.getInt(KEY_EXPLORE_TASTE_VER, -1);
    }

    public static void saveHomeSnapshot(Context ctx,
                                        MusicModels.HomeFeed feed,
                                        List<MusicModels.Track> smartPicks,
                                        List<MusicModels.CollectionItem> dailyMixes) {
        if (ctx == null || feed == null || feed.shelves.isEmpty()) return;
        try {
            JSONObject root = new JSONObject();
            root.put("feed", homeFeedToJson(feed));
            root.put("smartPicks", tracksToJson(smartPicks));
            root.put("dailyMixes", collectionsToJson(dailyMixes));
            writeFileAtomic(ctx, FILE_HOME, root.toString());
        SharedPreferences sp = prefs(ctx);
            int tv = sp.getInt(KEY_TASTE_VER, 1);
            sp.edit()
                    .putBoolean(KEY_HOME_PLAYED, false)
                    .putInt(KEY_HOME_TASTE_VER, tv)
                .apply();
        } catch (Throwable ignored) {
    }
    }

    public static HomeSnapshot loadHomeSnapshot(Context ctx) {
        if (ctx == null) return null;
        try {
            String raw = readFile(ctx, FILE_HOME);
            if (raw == null || raw.isEmpty()) return null;
            JSONObject root = new JSONObject(raw);
            HomeSnapshot snap = new HomeSnapshot();
            jsonToHomeFeed(root.optJSONObject("feed"), snap.feed);
            jsonToTracks(root.optJSONArray("smartPicks"), snap.smartPicks);
            jsonToCollections(root.optJSONArray("dailyMixes"), snap.dailyMixes);
            if (snap.feed.shelves.isEmpty() && snap.smartPicks.isEmpty()) return null;
            return snap;
        } catch (Throwable ignored) {
            return null;
    }
    }

    public static void saveExploreSnapshot(Context ctx,
                                           List<MusicModels.Track> trendingSongs,
                                           List<MusicModels.Track> videoCharts,
                                           List<MusicModels.Track> vibeDiscovery,
                                           MusicModels.HomeFeed explore,
                                           List<MusicModels.MoodSection> moods) {
        if (ctx == null) return;
        boolean hasTr = trendingSongs != null && !trendingSongs.isEmpty();
        boolean hasCh = videoCharts != null && !videoCharts.isEmpty();
        boolean hasEx = explore != null && !explore.shelves.isEmpty();
        if (!hasTr && !hasCh && !hasEx) return;
        try {
            JSONObject root = new JSONObject();
            root.put("trendingSongs", tracksToJson(trendingSongs));
            root.put("videoCharts", tracksToJson(videoCharts));
            root.put("vibeDiscovery", tracksToJson(vibeDiscovery));
            root.put("explore", homeFeedToJson(explore));
            root.put("moods", moodSectionsToJson(moods));
            writeFileAtomic(ctx, FILE_EXPLORE, root.toString());
        SharedPreferences sp = prefs(ctx);
            int tv = sp.getInt(KEY_TASTE_VER, 1);
            sp.edit()
                    .putBoolean(KEY_EXPLORE_PLAYED, false)
                    .putInt(KEY_EXPLORE_TASTE_VER, tv)
                .apply();
        } catch (Throwable ignored) {
    }
    }

    public static ExploreSnapshot loadExploreSnapshot(Context ctx) {
        if (ctx == null) return null;
        try {
            String raw = readFile(ctx, FILE_EXPLORE);
            if (raw == null || raw.isEmpty()) return null;
            JSONObject root = new JSONObject(raw);
            ExploreSnapshot snap = new ExploreSnapshot();
            jsonToTracks(root.optJSONArray("trendingSongs"), snap.trendingSongs);
            jsonToTracks(root.optJSONArray("videoCharts"), snap.videoCharts);
            jsonToTracks(root.optJSONArray("vibeDiscovery"), snap.vibeDiscovery);
            jsonToHomeFeed(root.optJSONObject("explore"), snap.explore);
            jsonToMoodSections(root.optJSONArray("moods"), snap.moods);
            if (snap.trendingSongs.isEmpty() && snap.videoCharts.isEmpty()
                    && snap.explore.shelves.isEmpty()) {
            return null;
    }
            return snap;
        } catch (Throwable ignored) {
            return null;
    }
    }

    // ==================== JSON SERIALIZATION HELPERS ====================

    private static JSONObject trackToJson(MusicModels.Track t) throws Exception {
        JSONObject o = new JSONObject();
        o.put("id", t.videoId != null ? t.videoId : "");
        o.put("t", t.title != null ? t.title : "");
        o.put("a", t.artist != null ? t.artist : "");
        o.put("aid", t.artistId != null ? t.artistId : "");
        o.put("al", t.album != null ? t.album : "");
        o.put("alid", t.albumId != null ? t.albumId : "");
        o.put("th", t.thumb != null ? t.thumb : "");
        o.put("ds", t.durationSec);
        o.put("dt", t.durationText != null ? t.durationText : "");
        o.put("v", t.isVideo);
        return o;
    }

    private static MusicModels.Track jsonToTrack(JSONObject o) {
        MusicModels.Track t = new MusicModels.Track();
        if (o == null) return t;
        t.videoId = o.optString("id", "");
        t.title = o.optString("t", "");
        t.artist = o.optString("a", "");
        t.artistId = o.optString("aid", "");
        t.album = o.optString("al", "");
        t.albumId = o.optString("alid", "");
        t.thumb = o.optString("th", "");
        t.durationSec = o.optLong("ds", 0L);
        t.durationText = o.optString("dt", "");
        t.isVideo = o.optBoolean("v", false);
        return t;
    }

    private static JSONArray tracksToJson(List<MusicModels.Track> list) throws Exception {
        JSONArray arr = new JSONArray();
        if (list != null) {
            for (MusicModels.Track t : list) {
                if (t != null && t.videoId != null && !t.videoId.isEmpty()) {
                    arr.put(trackToJson(t));
    }
    }
    }
        return arr;
    }

    private static void jsonToTracks(JSONArray arr, List<MusicModels.Track> out) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) {
                MusicModels.Track t = jsonToTrack(o);
                if (!t.videoId.isEmpty()) out.add(t);
    }
    }
    }

    private static JSONArray collectionsToJson(List<MusicModels.CollectionItem> list) throws Exception {
        JSONArray arr = new JSONArray();
        if (list != null) {
            for (MusicModels.CollectionItem c : list) {
                if (c == null) continue;
        JSONObject o = new JSONObject();
                o.put("id", c.id != null ? c.id : "");
                o.put("pid", c.playlistId != null ? c.playlistId : "");
                o.put("t", c.title != null ? c.title : "");
                o.put("s", c.subtitle != null ? c.subtitle : "");
                o.put("th", c.thumb != null ? c.thumb : "");
                o.put("ty", c.type);
                if (c.asTrack != null) o.put("tr", trackToJson(c.asTrack));
                arr.put(o);
    }
    }
        return arr;
    }

    private static void jsonToCollections(JSONArray arr, List<MusicModels.CollectionItem> out) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            MusicModels.CollectionItem c = new MusicModels.CollectionItem();
            c.id = o.optString("id", "");
            c.playlistId = o.optString("pid", "");
            c.title = o.optString("t", "");
            c.subtitle = o.optString("s", "");
            c.thumb = o.optString("th", "");
            c.type = o.optInt("ty", MusicModels.TYPE_PLAYLIST);
            JSONObject tr = o.optJSONObject("tr");
            if (tr != null) c.asTrack = jsonToTrack(tr);
            out.add(c);
    }
    }

    private static JSONObject homeFeedToJson(MusicModels.HomeFeed feed) throws Exception {
            JSONObject root = new JSONObject();
        JSONArray chips = new JSONArray();
        JSONArray shelves = new JSONArray();
        if (feed != null) {
            for (MusicModels.HomeChip ch : feed.chips) {
                if (ch == null) continue;
        JSONObject o = new JSONObject();
                o.put("t", ch.title != null ? ch.title : "");
                o.put("b", ch.browseId != null ? ch.browseId : "");
                o.put("p", ch.params != null ? ch.params : "");
                o.put("db", ch.deselectBrowseId != null ? ch.deselectBrowseId : "");
                o.put("dp", ch.deselectParams != null ? ch.deselectParams : "");
                chips.put(o);
    }
            for (MusicModels.HomeShelf sh : feed.shelves) {
                if (sh == null) continue;
        JSONObject o = new JSONObject();
                o.put("t", sh.title != null ? sh.title : "");
                o.put("s", sh.strapline != null ? sh.strapline : "");
                o.put("qp", sh.isQuickPicks);
                o.put("tr", tracksToJson(sh.tracks));
                o.put("it", collectionsToJson(sh.items));
                shelves.put(o);
    }
    }
        root.put("chips", chips);
        root.put("shelves", shelves);
        return root;
    }

    private static void jsonToHomeFeed(JSONObject root, MusicModels.HomeFeed out) {
        if (root == null) return;
        JSONArray chips = root.optJSONArray("chips");
        if (chips != null) {
            for (int i = 0; i < chips.length(); i++) {
                JSONObject o = chips.optJSONObject(i);
            if (o == null) continue;
                MusicModels.HomeChip ch = new MusicModels.HomeChip();
                ch.title = o.optString("t", "");
                ch.browseId = o.optString("b", "");
                ch.params = o.optString("p", "");
                ch.deselectBrowseId = o.optString("db", "");
                ch.deselectParams = o.optString("dp", "");
                out.chips.add(ch);
    }
    }
        JSONArray shelves = root.optJSONArray("shelves");
        if (shelves != null) {
            for (int i = 0; i < shelves.length(); i++) {
                JSONObject o = shelves.optJSONObject(i);
            if (o == null) continue;
                MusicModels.HomeShelf sh = new MusicModels.HomeShelf();
                sh.title = o.optString("t", "");
                sh.strapline = o.optString("s", "");
                sh.isQuickPicks = o.optBoolean("qp", false);
                jsonToTracks(o.optJSONArray("tr"), sh.tracks);
                jsonToCollections(o.optJSONArray("it"), sh.items);
                out.shelves.add(sh);
    }
    }
    }

    private static JSONArray moodSectionsToJson(List<MusicModels.MoodSection> list) throws Exception {
        JSONArray arr = new JSONArray();
        if (list != null) {
            for (MusicModels.MoodSection sec : list) {
                if (sec == null) continue;
        JSONObject o = new JSONObject();
                o.put("t", sec.title != null ? sec.title : "");
                JSONArray items = new JSONArray();
                for (MusicModels.MoodGenre mg : sec.items) {
                    if (mg == null) continue;
                    JSONObject mo = new JSONObject();
                    mo.put("t", mg.title != null ? mg.title : "");
                    mo.put("c", mg.stripeColor);
                    mo.put("b", mg.browseId != null ? mg.browseId : "");
                    mo.put("p", mg.params != null ? mg.params : "");
                    items.put(mo);
    }
                o.put("it", items);
                arr.put(o);
    }
    }
        return arr;
    }

    private static void jsonToMoodSections(JSONArray arr, List<MusicModels.MoodSection> out) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            MusicModels.MoodSection sec = new MusicModels.MoodSection();
            sec.title = o.optString("t", "");
            JSONArray items = o.optJSONArray("it");
            if (items != null) {
                for (int j = 0; j < items.length(); j++) {
                    JSONObject mo = items.optJSONObject(j);
                    if (mo == null) continue;
                    MusicModels.MoodGenre mg = new MusicModels.MoodGenre();
                    mg.title = mo.optString("t", "");
                    mg.stripeColor = mo.optInt("c", 0xFFFF3D57);
                    mg.browseId = mo.optString("b", "");
                    mg.params = mo.optString("p", "");
                    sec.items.add(mg);
    }
    }
            if (!sec.items.isEmpty()) out.add(sec);
    }
    }

    private static void writeFileAtomic(Context ctx, String name, String content) throws Exception {
        File dir = ctx.getApplicationContext().getFilesDir();
        File tmp = new File(dir, name + ".tmp");
        File dst = new File(dir, name);
        FileOutputStream fos = null;
        try {
            fos = new FileOutputStream(tmp);
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.flush();
        } finally {
            if (fos != null) try { fos.close(); } catch (Exception ignored) {}
    }
        if (dst.exists()) dst.delete();
        tmp.renameTo(dst);
    }

    private static String readFile(Context ctx, String name) throws Exception {
        File f = new File(ctx.getApplicationContext().getFilesDir(), name);
        if (!f.exists() || f.length() == 0) return null;
        FileInputStream fis = null;
        try {
            fis = new FileInputStream(f);
            byte[] buf = new byte[(int) f.length()];
            int off = 0;
            while (off < buf.length) {
                int r = fis.read(buf, off, buf.length - off);
                if (r <= 0) break;
                off += r;
    }
            return new String(buf, 0, off, StandardCharsets.UTF_8);
        } finally {
            if (fis != null) try { fis.close(); } catch (Exception ignored) {}
    }
    }
    }
