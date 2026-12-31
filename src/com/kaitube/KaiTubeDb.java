package com.kaitube;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure platform-SDK SQLite database for KaiTube's zero-account local library:
 *  - subscriptions
 *  - watch history + exact resume timestamps
 *  - local playlists + playlist items
 *  - offline downloads metadata
 *  - recent searches & onboarding interests
 *  - JSON export/import backup
 */
public final class KaiTubeDb extends SQLiteOpenHelper {

    private static final String DB_NAME = "kaitube.db";
    private static final int DB_VERSION = 3;
    private static volatile KaiTubeDb instance;
    private final Context appCtx;

    public static KaiTubeDb get(Context ctx) {
        if (instance == null) {
            synchronized (KaiTubeDb.class) {
        if (instance == null) {
                    instance = new KaiTubeDb(ctx.getApplicationContext());
                }
                }
                }
        return instance;
                }

    private KaiTubeDb(Context ctx) {
        super(ctx, DB_NAME, null, DB_VERSION);
        this.appCtx = ctx.getApplicationContext();
                }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE subscriptions ("
                + "url TEXT PRIMARY KEY, name TEXT, avatar TEXT, subscribed_at INTEGER)");
        db.execSQL("CREATE TABLE history ("
                + "video_id TEXT PRIMARY KEY, url TEXT, title TEXT, channel_name TEXT, "
                + "channel_url TEXT, thumb TEXT, duration_sec INTEGER, resume_ms INTEGER, watched_at INTEGER)");
        db.execSQL("CREATE TABLE playlists ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT UNIQUE, created_at INTEGER)");
        db.execSQL("CREATE TABLE playlist_items ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, playlist_id INTEGER, video_id TEXT, "
                + "url TEXT, title TEXT, channel_name TEXT, thumb TEXT, duration_sec INTEGER, added_at INTEGER)");
        db.execSQL("CREATE TABLE downloads ("
                + "video_id TEXT PRIMARY KEY, url TEXT, title TEXT, channel_name TEXT, thumb TEXT, "
                + "quality TEXT, audio_only INTEGER, local_path TEXT, sub_path TEXT, "
                + "total_bytes INTEGER, downloaded_bytes INTEGER, status INTEGER, duration_sec INTEGER)");
        db.execSQL("CREATE TABLE recent_searches (query TEXT PRIMARY KEY, searched_at INTEGER)");
        db.execSQL("CREATE TABLE interests (topic TEXT PRIMARY KEY)");

        // Default local playlist: Watch later
        ContentValues cv = new ContentValues();
        cv.put("name", "Watch later");
        cv.put("created_at", System.currentTimeMillis());
        db.insertWithOnConflict("playlists", null, cv, SQLiteDatabase.CONFLICT_IGNORE);
        createMusicTables(db);
                }

    private void createMusicTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS music_history ("
                + "video_id TEXT PRIMARY KEY, title TEXT, artist TEXT, artist_id TEXT, "
                + "album TEXT, thumb TEXT, duration_sec INTEGER, played_at INTEGER)");
        db.execSQL("CREATE TABLE IF NOT EXISTS music_liked ("
                + "video_id TEXT PRIMARY KEY, title TEXT, artist TEXT, artist_id TEXT, "
                + "album TEXT, thumb TEXT, duration_sec INTEGER, liked_at INTEGER)");
        db.execSQL("CREATE TABLE IF NOT EXISTS music_playlists ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT UNIQUE, created_at INTEGER)");
        db.execSQL("CREATE TABLE IF NOT EXISTS music_playlist_tracks ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, playlist_id INTEGER, video_id TEXT, "
                + "title TEXT, artist TEXT, artist_id TEXT, album TEXT, thumb TEXT, "
                + "duration_sec INTEGER, added_at INTEGER)");
        db.execSQL("CREATE TABLE IF NOT EXISTS music_recent_searches ("
                + "query TEXT PRIMARY KEY, searched_at INTEGER)");
        db.execSQL("CREATE TABLE IF NOT EXISTS music_subscribed_artists ("
                + "artist_id TEXT PRIMARY KEY, name TEXT, thumb TEXT, subtitle TEXT, subscribed_at INTEGER)");
        db.execSQL("CREATE TABLE IF NOT EXISTS music_saved_playlists ("
                + "browse_id TEXT PRIMARY KEY, title TEXT, subtitle TEXT, thumb TEXT, item_type INTEGER, saved_at INTEGER)");
                }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 3) {
        createMusicTables(db);
                }
                }

    // ---- Interests ----
    public void saveInterests(List<String> topics) {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("interests", null, null);
        for (String t : topics) {
        ContentValues cv = new ContentValues();
            cv.put("topic", t);
            db.insertWithOnConflict("interests", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
                }
                }

    public List<String> getInterests() {
        List<String> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery("SELECT topic FROM interests", null);
        try {
            while (c.moveToNext()) {
                out.add(c.getString(0));
                }
        } finally {
            c.close();
                }
        return out;
                }

    // ---- Subscriptions ----
    public boolean isSubscribed(String channelUrl) {
        if (channelUrl == null || channelUrl.isEmpty()) return false;
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT 1 FROM subscriptions WHERE url = ?", new String[]{channelUrl});
        try {
            return c.moveToFirst();
        } finally {
            c.close();
                }
                }

    public void setSubscribed(String channelUrl, String name, String avatar, boolean sub) {
        if (channelUrl == null || channelUrl.isEmpty()) return;
        SQLiteDatabase db = getWritableDatabase();
        if (sub) {
        ContentValues cv = new ContentValues();
            cv.put("url", channelUrl);
            cv.put("name", name == null ? "" : name);
            cv.put("avatar", avatar == null ? "" : avatar);
            cv.put("subscribed_at", System.currentTimeMillis());
            db.insertWithOnConflict("subscriptions", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
        } else {
            db.delete("subscriptions", "url = ?", new String[]{channelUrl});
                }
                }

    public List<KaiTubeModels.ChannelData> getSubscriptions() {
        List<KaiTubeModels.ChannelData> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT url, name, avatar FROM subscriptions ORDER BY subscribed_at DESC", null);
        try {
            while (c.moveToNext()) {
                KaiTubeModels.ChannelData ch = new KaiTubeModels.ChannelData();
                ch.url = c.getString(0);
                ch.name = c.getString(1);
                ch.avatarUrl = c.getString(2);
                out.add(ch);
                }
        } finally {
            c.close();
                }
        return out;
                }

    // ---- History ----
    public long getResumePositionMs(String videoId) {
        if (videoId == null || videoId.isEmpty()) return 0L;
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT resume_ms FROM history WHERE video_id = ? LIMIT 1",
                new String[]{videoId});
        try {
            if (c.moveToFirst()) return Math.max(0L, c.getLong(0));
        } finally {
            c.close();
                }
        return 0L;
                }

    public void recordHistory(KaiTubeModels.VideoItem v, long resumeMs) {
        if (v == null || v.id == null || v.id.isEmpty()) return;
        ContentValues cv = new ContentValues();
        cv.put("video_id", v.id);
        cv.put("url", v.url);
        cv.put("title", v.title);
        cv.put("channel_name", v.channelName);
        cv.put("channel_url", v.channelUrl);
        cv.put("thumb", v.thumbnailUrl);
        cv.put("duration_sec", v.durationSec);
        cv.put("resume_ms", resumeMs);
        cv.put("watched_at", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("history", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
                }

    public List<KaiTubeModels.VideoItem> getHistory(int limit) {
        List<KaiTubeModels.VideoItem> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT video_id, url, title, channel_name, channel_url, thumb, duration_sec, resume_ms, watched_at "
                        + "FROM history ORDER BY watched_at DESC LIMIT ?",
                new String[]{String.valueOf(limit)});
        try {
            while (c.moveToNext()) {
                KaiTubeModels.VideoItem v = new KaiTubeModels.VideoItem();
                v.id = c.getString(0);
                v.url = c.getString(1);
                v.title = c.getString(2);
                v.channelName = c.getString(3);
                v.channelUrl = c.getString(4);
                v.thumbnailUrl = c.getString(5);
                v.durationSec = c.getLong(6);
                v.resumePosMs = c.getLong(7);
                v.watchedAt = c.getLong(8);
                out.add(v);
                }
        } finally {
            c.close();
                }
        return out;
                }

    public void deleteHistoryItem(String videoId) {
        if (videoId == null || videoId.isEmpty()) return;
        getWritableDatabase().delete("history", "video_id=?", new String[]{videoId});
                }

    public void clearHistory() {
        getWritableDatabase().delete("history", null, null);
                }

    // ---- Playlists ----
    public long getOrCreateLikedPlaylistId() {
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT id FROM playlists WHERE name = ? LIMIT 1", new String[]{"Liked Videos"});
        try {
            if (c.moveToFirst()) return c.getLong(0);
        } finally {
            c.close();
                }
        return createPlaylist("Liked Videos");
                }

    public boolean isVideoLiked(String videoId) {
        if (videoId == null || videoId.isEmpty()) return false;
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT 1 FROM playlist_items i INNER JOIN playlists p ON i.playlist_id = p.id "
                        + "WHERE p.name = ? AND i.video_id = ? LIMIT 1",
                new String[]{"Liked Videos", videoId});
        try {
            return c.moveToFirst();
        } finally {
            c.close();
                }
                }

    public boolean toggleLikeVideo(KaiTubeModels.VideoItem v) {
        if (v == null || v.id == null || v.id.isEmpty()) return false;
        long plId = getOrCreateLikedPlaylistId();
        if (isVideoLiked(v.id)) {
            getWritableDatabase().delete("playlist_items",
                    "playlist_id = ? AND video_id = ?",
                    new String[]{String.valueOf(plId), v.id});
            return false;
        } else {
            addToPlaylist(plId, v);
            return true;
                }
                }

    public long createPlaylist(String name) {
        ContentValues cv = new ContentValues();
        cv.put("name", name);
        cv.put("created_at", System.currentTimeMillis());
        return getWritableDatabase().insertWithOnConflict("playlists", null, cv, SQLiteDatabase.CONFLICT_IGNORE);
                }

    public void addToPlaylist(long playlistId, KaiTubeModels.VideoItem v) {
        ContentValues cv = new ContentValues();
        cv.put("playlist_id", playlistId);
        cv.put("video_id", v.id);
        cv.put("url", v.url);
        cv.put("title", v.title);
        cv.put("channel_name", v.channelName);
        cv.put("thumb", v.thumbnailUrl);
        cv.put("duration_sec", v.durationSec);
        cv.put("added_at", System.currentTimeMillis());
        getWritableDatabase().insert("playlist_items", null, cv);
                }

    public boolean deletePlaylist(long playlistId) {
        if (playlistId <= 0) return false;
        SQLiteDatabase wdb = getWritableDatabase();
        wdb.delete("playlist_items", "playlist_id = ?", new String[]{String.valueOf(playlistId)});
        int rows = wdb.delete("playlists", "id = ?", new String[]{String.valueOf(playlistId)});
        return rows > 0;
    }

    public List<KaiTubeModels.PlaylistData> getPlaylists() {
        List<KaiTubeModels.PlaylistData> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT p.id, p.name, COUNT(i.id), "
                        + "(SELECT t.thumb FROM playlist_items t WHERE t.playlist_id = p.id "
                        + "AND t.thumb IS NOT NULL AND t.thumb != '' ORDER BY t.id ASC LIMIT 1) "
                        + "FROM playlists p "
                        + "LEFT JOIN playlist_items i ON p.id = i.playlist_id "
                        + "GROUP BY p.id ORDER BY p.created_at ASC", null);
        try {
            while (c.moveToNext()) {
                KaiTubeModels.PlaylistData pl = new KaiTubeModels.PlaylistData();
                pl.id = c.getLong(0);
                pl.name = c.getString(1);
                pl.videoCount = c.getInt(2);
                pl.coverUrl = c.getString(3) != null ? c.getString(3) : "";
                out.add(pl);
                }
        } finally {
            c.close();
                }
        return out;
                }

    public List<KaiTubeModels.VideoItem> getPlaylistItems(long playlistId) {
        List<KaiTubeModels.VideoItem> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT video_id, url, title, channel_name, thumb, duration_sec FROM playlist_items "
                        + "WHERE playlist_id = ? ORDER BY added_at DESC",
                new String[]{String.valueOf(playlistId)});
        try {
            while (c.moveToNext()) {
                KaiTubeModels.VideoItem v = new KaiTubeModels.VideoItem();
                v.id = c.getString(0);
                v.url = c.getString(1);
                v.title = c.getString(2);
                v.channelName = c.getString(3);
                v.thumbnailUrl = c.getString(4);
                v.durationSec = c.getLong(5);
                out.add(v);
                }
        } finally {
            c.close();
                }
        return out;
                }

    // ---- Recent Searches ----
    public void addRecentSearch(String q) {
        if (q == null || q.trim().isEmpty()) return;
        ContentValues cv = new ContentValues();
        cv.put("query", q.trim());
        cv.put("searched_at", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("recent_searches", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
                }

    public List<String> getRecentSearches() {
        List<String> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT query FROM recent_searches ORDER BY searched_at DESC LIMIT 8", null);
        try {
            while (c.moveToNext()) {
                out.add(c.getString(0));
                }
        } finally {
            c.close();
                }
        return out;
                }

    public void deleteRecentSearch(String q) {
        if (q == null || q.trim().isEmpty()) return;
        getWritableDatabase().delete("recent_searches", "query=?", new String[]{q.trim()});
                }

    public void clearRecentSearches() {
        getWritableDatabase().delete("recent_searches", null, null);
                }

    // ---- Downloads ----
    public void upsertDownload(KaiTubeModels.DownloadItem d) {
        ContentValues cv = new ContentValues();
        cv.put("video_id", d.videoId);
        cv.put("url", d.videoUrl);
        cv.put("title", d.title);
        cv.put("channel_name", d.channelName);
        cv.put("thumb", d.thumbnailUrl);
        cv.put("quality", d.qualityLabel);
        cv.put("audio_only", d.audioOnly ? 1 : 0);
        cv.put("local_path", d.localPath);
        cv.put("sub_path", d.localSubPath);
        cv.put("total_bytes", d.totalBytes);
        cv.put("downloaded_bytes", d.downloadedBytes);
        cv.put("status", d.status);
        cv.put("duration_sec", d.durationSec);
        getWritableDatabase().insertWithOnConflict("downloads", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
                }

    public List<KaiTubeModels.DownloadItem> getDownloads() {
        List<KaiTubeModels.DownloadItem> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT video_id, url, title, channel_name, thumb, quality, audio_only, "
                        + "local_path, sub_path, total_bytes, downloaded_bytes, status, duration_sec "
                        + "FROM downloads", null);
        try {
            while (c.moveToNext()) {
                KaiTubeModels.DownloadItem d = new KaiTubeModels.DownloadItem();
                d.videoId = c.getString(0);
                d.videoUrl = c.getString(1);
                d.title = c.getString(2);
                d.channelName = c.getString(3);
                d.thumbnailUrl = c.getString(4);
                d.qualityLabel = c.getString(5);
                d.audioOnly = c.getInt(6) == 1;
                d.localPath = c.getString(7);
                d.localSubPath = c.getString(8);
                d.totalBytes = c.getLong(9);
                d.downloadedBytes = c.getLong(10);
                d.status = c.getInt(11);
                d.durationSec = c.getLong(12);
                out.add(d);
                }
        } finally {
            c.close();
                }
        return out;
                }

    public void deleteDownload(String videoId) {
        getWritableDatabase().delete("downloads", "video_id = ?", new String[]{videoId});
                }

    // ---- Full App Backup JSON Export (Video + Music + Followed Artists + Themes + Settings) ----
    public String exportBackupJson() {
        try {
            JSONObject root = new JSONObject();
            root.put("format", "kaitube_full_backup_v2");
            root.put("exportedAt", System.currentTimeMillis());

            // Video Subscriptions & Interests
            JSONArray subs = new JSONArray();
            for (KaiTubeModels.ChannelData ch : getSubscriptions()) {
                JSONObject o = new JSONObject();
                o.put("url", ch.url);
                o.put("name", ch.name);
                o.put("avatar", ch.avatarUrl);
                subs.put(o);
                }
            root.put("subscriptions", subs);
            root.put("interests", new JSONArray(getInterests()));

            // Music Followed/Subscribed Artists
            JSONArray subArtists = new JSONArray();
            for (MusicModels.SubscribedArtist a : getSubscribedArtists()) {
                JSONObject ao = new JSONObject();
                ao.put("id", a.artistId);
                ao.put("name", a.name);
                ao.put("thumb", a.thumb);
                ao.put("subtitle", a.subtitle);
                subArtists.put(ao);
                }
            root.put("subscribedArtists", subArtists);

            // Music Saved Online Playlists & Albums
            JSONArray savedOnline = new JSONArray();
            for (MusicModels.SavedPlaylist sp : getSavedPlaylists()) {
                JSONObject spo = new JSONObject();
                spo.put("browseId", sp.browseId);
                spo.put("title", sp.title);
                spo.put("subtitle", sp.subtitle);
                spo.put("thumb", sp.thumb);
                spo.put("itemType", sp.itemType);
                savedOnline.put(spo);
                }
            root.put("savedOnlineCollections", savedOnline);

            // Music Liked Songs
            JSONArray likedArr = new JSONArray();
            for (MusicModels.Track t : getLikedSongs()) {
                JSONObject o = new JSONObject();
                o.put("id", t.videoId); o.put("title", t.title); o.put("artist", t.artist);
                o.put("artistId", t.artistId); o.put("album", t.album); o.put("thumb", t.thumb);
                o.put("dur", t.durationSec);
                likedArr.put(o);
                }
            root.put("likedSongs", likedArr);

            // Music Local Playlists
            JSONArray mplArr = new JSONArray();
            for (MusicModels.MusicPlaylist pl : getMusicPlaylists()) {
                JSONObject po = new JSONObject();
                po.put("name", pl.name);
                JSONArray tracks = new JSONArray();
                for (MusicModels.Track t : getMusicPlaylistTracks(pl.id)) {
                JSONObject o = new JSONObject();
                    o.put("id", t.videoId); o.put("title", t.title); o.put("artist", t.artist);
                    o.put("artistId", t.artistId); o.put("album", t.album); o.put("thumb", t.thumb);
                    o.put("dur", t.durationSec);
                    tracks.put(o);
                }
                po.put("tracks", tracks);
                mplArr.put(po);
                }
            root.put("musicPlaylists", mplArr);

            // Music Brain + All Themes & Settings
            root.put("musicBrain", new JSONObject(MusicBrainEngine.get(appCtx).exportJson()));
            root.put("appPrefs", MusicSettingsActivity.exportPrefsToJson(
                    appCtx.getSharedPreferences("kaitube_prefs", Context.MODE_PRIVATE)));
            root.put("playerStylePrefs", MusicSettingsActivity.exportPrefsToJson(
                    appCtx.getSharedPreferences("kaitube_music_player_style_v2", Context.MODE_PRIVATE)));
            root.put("musicSettingsPrefs", MusicSettingsActivity.exportPrefsToJson(
                    appCtx.getSharedPreferences("kaitube_music_settings_v1", Context.MODE_PRIVATE)));

            return root.toString(2);
        } catch (Throwable t) {
            return "{}";
                }
                }

    public int importBackupJson(String json) {
        int restored = 0;
        try {
            JSONObject root = new JSONObject(json);
            JSONArray subs = root.optJSONArray("subscriptions");
            if (subs != null) {
                for (int i = 0; i < subs.length(); i++) {
                    JSONObject o = subs.optJSONObject(i);
                    if (o == null) continue;
                    String url = o.optString("url", "");
                    String name = o.optString("name", "");
                    String av = o.optString("avatar", "");
                    if (!url.isEmpty()) {
                        setSubscribed(url, name, av, true);
                        restored++;
                }
                }
                }
            JSONArray subArtists = root.optJSONArray("subscribedArtists");
            if (subArtists != null) {
                for (int i = 0; i < subArtists.length(); i++) {
                    JSONObject ao = subArtists.optJSONObject(i);
                    if (ao == null) continue;
                    String aid = ao.optString("id", "");
                    if (!aid.isEmpty() && !isArtistSubscribed(aid)) {
                        toggleSubscribeArtist(aid, ao.optString("name", ""),
                                ao.optString("thumb", ""), ao.optString("subtitle", ""));
                        restored++;
                }
                }
                }
            JSONArray savedOnline = root.optJSONArray("savedOnlineCollections");
            if (savedOnline != null) {
                for (int i = 0; i < savedOnline.length(); i++) {
                    JSONObject spo = savedOnline.optJSONObject(i);
                    if (spo == null) continue;
                    String bid = spo.optString("browseId", "");
                    if (!bid.isEmpty() && !isPlaylistSaved(bid)) {
                        toggleSavePlaylist(bid, spo.optString("title", ""),
                                spo.optString("subtitle", ""), spo.optString("thumb", ""),
                                spo.optInt("itemType", MusicModels.TYPE_PLAYLIST));
                        restored++;
                }
                }
                }
            JSONArray likedArr = root.optJSONArray("likedSongs");
            if (likedArr != null) {
                for (int i = 0; i < likedArr.length(); i++) {
                    JSONObject o = likedArr.optJSONObject(i);
                    if (o == null) continue;
                    String id = o.optString("id", "");
                    if (id.isEmpty() || isMusicLiked(id)) continue;
                MusicModels.Track t = new MusicModels.Track();
                    t.videoId = id; t.title = o.optString("title", "Unknown");
                    t.artist = o.optString("artist", ""); t.artistId = o.optString("artistId", "");
                    t.album = o.optString("album", ""); t.thumb = o.optString("thumb", "");
                    t.durationSec = o.optLong("dur", 0L);
                    toggleMusicLike(t);
                        restored++;
                }
                }
            JSONArray mplArr = root.optJSONArray("musicPlaylists");
            if (mplArr == null) mplArr = root.optJSONArray("playlists");
            if (mplArr != null) {
                for (int i = 0; i < mplArr.length(); i++) {
                    JSONObject o = mplArr.optJSONObject(i);
                    if (o == null) continue;
                    String name = o.optString("name", "");
                    if (name.isEmpty()) continue;
                    JSONArray tracks = o.optJSONArray("tracks");
                    if (tracks != null) {
                        long pid = createMusicPlaylist(name);
                        if (pid > 0) {
                        restored++;
                            for (int j = 0; j < tracks.length(); j++) {
                                JSONObject to = tracks.optJSONObject(j);
                                if (to == null || to.optString("id", "").isEmpty()) continue;
                MusicModels.Track t = new MusicModels.Track();
                                t.videoId = to.optString("id", ""); t.title = to.optString("title", "Unknown");
                                t.artist = to.optString("artist", ""); t.artistId = to.optString("artistId", "");
                                t.album = to.optString("album", ""); t.thumb = to.optString("thumb", "");
                                t.durationSec = to.optLong("dur", 0L);
                                addTrackToMusicPlaylist(pid, t);
                }
                }
        } else {
                        createPlaylist(name);
                        restored++;
                }
                }
                }
            JSONObject brainObj = root.optJSONObject("musicBrain");
            if (brainObj != null) {
                MusicBrainEngine.get(appCtx).importJson(brainObj.toString());
                MusicBrainEngine.get(appCtx).markOnboardingDone(true);
                        restored++;
                }
            if (root.has("appPrefs")) {
                MusicSettingsActivity.importPrefsFromJson(
                        appCtx.getSharedPreferences("kaitube_prefs", Context.MODE_PRIVATE),
                        root.optJSONObject("appPrefs"));
                        restored++;
                }
            if (root.has("playerStylePrefs")) {
                MusicSettingsActivity.importPrefsFromJson(
                        appCtx.getSharedPreferences("kaitube_music_player_style_v2", Context.MODE_PRIVATE),
                        root.optJSONObject("playerStylePrefs"));
                        restored++;
                }
            if (root.has("musicSettingsPrefs")) {
                MusicSettingsActivity.importPrefsFromJson(
                        appCtx.getSharedPreferences("kaitube_music_settings_v1", Context.MODE_PRIVATE),
                        root.optJSONObject("musicSettingsPrefs"));
                        restored++;
                }
            if (restored > 0) {
                MusicFeedSnapshotStore.markTasteChanged(appCtx);
                MusicHubController.markTasteDirty();
                }
        } catch (Throwable ignored) {
                }
        return restored;
                }

    // ==================== MUSIC MODE TABLES (ISOLATED FROM VIDEO) ====================

    public static final int MAX_MUSIC_HISTORY = 200;

    public void recordMusicPlay(MusicModels.Track t) {
        if (t == null || t.videoId == null || t.videoId.isEmpty()) return;
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("video_id", t.videoId);
        cv.put("title", t.title == null ? "" : t.title);
        cv.put("artist", t.artist == null ? "" : t.artist);
        cv.put("artist_id", t.artistId == null ? "" : t.artistId);
        cv.put("album", t.album == null ? "" : t.album);
        cv.put("thumb", t.thumb == null ? "" : t.thumb);
        cv.put("duration_sec", t.durationSec);
        cv.put("played_at", System.currentTimeMillis());
        db.insertWithOnConflict("music_history", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
        // Keep strictly top 200 most recently played songs so older items drop off cleanly
        try {
            db.execSQL("DELETE FROM music_history WHERE video_id NOT IN ("
                    + "SELECT video_id FROM music_history ORDER BY played_at DESC LIMIT " + MAX_MUSIC_HISTORY + ")");
        } catch (Throwable ignored) {}
        MusicFeedSnapshotStore.markSongPlayed(appCtx);
    }

    public int getMusicHistoryCount() {
        Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM music_history", null);
        try {
            if (c.moveToFirst()) return Math.min(MAX_MUSIC_HISTORY, c.getInt(0));
        } finally {
            c.close();
        }
        return 0;
    }

    public void deleteMusicHistoryItem(String videoId) {
        if (videoId == null || videoId.isEmpty()) return;
        getWritableDatabase().delete("music_history", "video_id=?", new String[]{videoId});
    }

    public void clearMusicHistory() {
        getWritableDatabase().delete("music_history", null, null);
    }

    public List<MusicModels.Track> getMusicHistory(int limit) {
        List<MusicModels.Track> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT video_id, title, artist, artist_id, album, thumb, duration_sec, played_at "
                        + "FROM music_history ORDER BY played_at DESC LIMIT ?",
                new String[]{String.valueOf(limit)});
        try {
            while (c.moveToNext()) {
                MusicModels.Track t = new MusicModels.Track();
                t.videoId = c.getString(0);
                t.title = c.getString(1);
                t.artist = c.getString(2);
                t.artistId = c.getString(3);
                t.album = c.getString(4);
                t.thumb = c.getString(5);
                t.durationSec = c.getLong(6);
                t.durationText = MusicModels.formatDuration(t.durationSec);
                t.playedAt = c.getLong(7);
                out.add(t);
                }
        } finally {
            c.close();
                }
        return out;
                }

    public boolean isMusicLiked(String videoId) {
        if (videoId == null || videoId.isEmpty()) return false;
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT 1 FROM music_liked WHERE video_id=?", new String[]{videoId});
        try {
            return c.moveToFirst();
        } finally {
            c.close();
                }
                }

    public boolean toggleMusicLike(MusicModels.Track t) {
        if (t == null || t.videoId == null || t.videoId.isEmpty()) return false;
        SQLiteDatabase db = getWritableDatabase();
        if (isMusicLiked(t.videoId)) {
            db.delete("music_liked", "video_id=?", new String[]{t.videoId});
            MusicBrainEngine.get(appCtx).recordLikeSignal(t.artist, false);
            return false;
                }
        ContentValues cv = new ContentValues();
        cv.put("video_id", t.videoId);
        cv.put("title", t.title == null ? "" : t.title);
        cv.put("artist", t.artist == null ? "" : t.artist);
        cv.put("artist_id", t.artistId == null ? "" : t.artistId);
        cv.put("album", t.album == null ? "" : t.album);
        cv.put("thumb", t.thumb == null ? "" : t.thumb);
        cv.put("duration_sec", t.durationSec);
        cv.put("liked_at", System.currentTimeMillis());
        db.insertWithOnConflict("music_liked", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
        MusicBrainEngine.get(appCtx).recordLikeSignal(t.artist, true);
            return true;
                }

    public List<MusicModels.Track> getLikedSongs() {
        List<MusicModels.Track> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT video_id, title, artist, artist_id, album, thumb, duration_sec, liked_at "
                        + "FROM music_liked ORDER BY liked_at DESC", null);
        try {
            while (c.moveToNext()) {
                MusicModels.Track t = new MusicModels.Track();
                t.videoId = c.getString(0);
                t.title = c.getString(1);
                t.artist = c.getString(2);
                t.artistId = c.getString(3);
                t.album = c.getString(4);
                t.thumb = c.getString(5);
                t.durationSec = c.getLong(6);
                t.durationText = MusicModels.formatDuration(t.durationSec);
                t.playedAt = c.getLong(7);
                out.add(t);
                }
        } finally {
            c.close();
                }
        return out;
                }

    public long createMusicPlaylist(String name) {
        if (name == null || name.trim().isEmpty()) return -1;
        ContentValues cv = new ContentValues();
        cv.put("name", name.trim());
        cv.put("created_at", System.currentTimeMillis());
        return getWritableDatabase().insertWithOnConflict(
                "music_playlists", null, cv, SQLiteDatabase.CONFLICT_IGNORE);
                }

    public void deleteMusicPlaylist(long playlistId) {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("music_playlist_tracks", "playlist_id=?", new String[]{String.valueOf(playlistId)});
        db.delete("music_playlists", "id=?", new String[]{String.valueOf(playlistId)});
                }

    public void addTrackToMusicPlaylist(long playlistId, MusicModels.Track t) {
        if (t == null || t.videoId == null || t.videoId.isEmpty()) return;
        SQLiteDatabase db = getWritableDatabase();
        db.delete("music_playlist_tracks", "playlist_id=? AND video_id=?",
                new String[]{String.valueOf(playlistId), t.videoId});
        ContentValues cv = new ContentValues();
        cv.put("playlist_id", playlistId);
        cv.put("video_id", t.videoId);
        cv.put("title", t.title == null ? "" : t.title);
        cv.put("artist", t.artist == null ? "" : t.artist);
        cv.put("artist_id", t.artistId == null ? "" : t.artistId);
        cv.put("album", t.album == null ? "" : t.album);
        cv.put("thumb", t.thumb == null ? "" : t.thumb);
        cv.put("duration_sec", t.durationSec);
        cv.put("added_at", System.currentTimeMillis());
        db.insert("music_playlist_tracks", null, cv);
                }

    public List<MusicModels.MusicPlaylist> getMusicPlaylists() {
        List<MusicModels.MusicPlaylist> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT p.id, p.name, p.created_at, "
                        + "(SELECT COUNT(*) FROM music_playlist_tracks t WHERE t.playlist_id=p.id), "
                        + "(SELECT thumb FROM music_playlist_tracks t WHERE t.playlist_id=p.id ORDER BY added_at DESC LIMIT 1) "
                        + "FROM music_playlists p ORDER BY p.created_at DESC", null);
        try {
            while (c.moveToNext()) {
                MusicModels.MusicPlaylist pl = new MusicModels.MusicPlaylist();
                pl.id = c.getLong(0);
                pl.name = c.getString(1);
                pl.createdAt = c.getLong(2);
                pl.trackCount = c.getInt(3);
                pl.coverThumb = c.isNull(4) ? "" : c.getString(4);
                out.add(pl);
                }
        } finally {
            c.close();
                }
        return out;
                }

    public List<MusicModels.Track> getMusicPlaylistTracks(long playlistId) {
        List<MusicModels.Track> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT video_id, title, artist, artist_id, album, thumb, duration_sec, added_at "
                        + "FROM music_playlist_tracks WHERE playlist_id=? ORDER BY added_at DESC",
                new String[]{String.valueOf(playlistId)});
        try {
            while (c.moveToNext()) {
                MusicModels.Track t = new MusicModels.Track();
                t.videoId = c.getString(0);
                t.title = c.getString(1);
                t.artist = c.getString(2);
                t.artistId = c.getString(3);
                t.album = c.getString(4);
                t.thumb = c.getString(5);
                t.durationSec = c.getLong(6);
                t.durationText = MusicModels.formatDuration(t.durationSec);
                t.playedAt = c.getLong(7);
                out.add(t);
                }
        } finally {
            c.close();
                }
        return out;
                }

    public void saveMusicSearch(String query) {
        if (query == null || query.trim().isEmpty()) return;
        ContentValues cv = new ContentValues();
        cv.put("query", query.trim());
        cv.put("searched_at", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict(
                "music_recent_searches", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
                }

    public List<String> getMusicRecentSearches(int limit) {
        List<String> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT query FROM music_recent_searches ORDER BY searched_at DESC LIMIT ?",
                new String[]{String.valueOf(limit)});
        try {
            while (c.moveToNext()) out.add(c.getString(0));
        } finally {
            c.close();
                }
        return out;
                }

    public void deleteMusicSearch(String query) {
        getWritableDatabase().delete("music_recent_searches", "query=?", new String[]{query});
                }

    // ---- Subscribed Music Artists (Isolated from Video Subscriptions) ----

    public boolean isArtistSubscribed(String artistId) {
        if (artistId == null || artistId.trim().isEmpty()) return false;
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT 1 FROM music_subscribed_artists WHERE artist_id=?",
                new String[]{artistId.trim()});
        try {
            return c.moveToFirst();
        } finally {
            c.close();
                }
                }

    public boolean toggleSubscribeArtist(String artistId, String name, String thumb, String subtitle) {
        if (artistId == null || artistId.trim().isEmpty()) return false;
        String key = artistId.trim();
        SQLiteDatabase db = getWritableDatabase();
        if (isArtistSubscribed(key)) {
            db.delete("music_subscribed_artists", "artist_id=?", new String[]{key});
            MusicBrainEngine.get(appCtx).recordSubscribeSignal(name, false);
            return false;
                }
        ContentValues cv = new ContentValues();
        cv.put("artist_id", key);
        cv.put("name", name == null ? "" : name.trim());
        cv.put("thumb", thumb == null ? "" : thumb);
        cv.put("subtitle", subtitle == null ? "" : subtitle);
            cv.put("subscribed_at", System.currentTimeMillis());
        db.insertWithOnConflict("music_subscribed_artists", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
        MusicBrainEngine.get(appCtx).recordSubscribeSignal(name, true);
            return true;
                }

    public List<MusicModels.SubscribedArtist> getSubscribedArtists() {
        List<MusicModels.SubscribedArtist> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT artist_id, name, thumb, subtitle, subscribed_at "
                        + "FROM music_subscribed_artists ORDER BY subscribed_at DESC", null);
        try {
            while (c.moveToNext()) {
                MusicModels.SubscribedArtist a = new MusicModels.SubscribedArtist();
                a.artistId = c.getString(0);
                a.name = c.getString(1);
                a.thumb = c.getString(2);
                a.subtitle = c.getString(3);
                a.subscribedAt = c.getLong(4);
                out.add(a);
                }
        } finally {
            c.close();
                }
        return out;
                }

    public int getSubscribedArtistCount() {
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM music_subscribed_artists", null);
        try {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            c.close();
                }
                }

    // ---- Saved Online Music Playlists & Albums ----

    public boolean isPlaylistSaved(String browseId) {
        if (browseId == null || browseId.trim().isEmpty()) return false;
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT 1 FROM music_saved_playlists WHERE browse_id=?",
                new String[]{browseId.trim()});
        try {
            return c.moveToFirst();
        } finally {
            c.close();
                }
                }

    public boolean toggleSavePlaylist(String browseId, String title, String subtitle, String thumb, int itemType) {
        if (browseId == null || browseId.trim().isEmpty()) return false;
        String key = browseId.trim();
        SQLiteDatabase db = getWritableDatabase();
        if (isPlaylistSaved(key)) {
            db.delete("music_saved_playlists", "browse_id=?", new String[]{key});
            return false;
                }
        ContentValues cv = new ContentValues();
        cv.put("browse_id", key);
        cv.put("title", title == null ? "" : title.trim());
        cv.put("subtitle", subtitle == null ? "" : subtitle);
        cv.put("thumb", thumb == null ? "" : thumb);
        cv.put("item_type", itemType);
        cv.put("saved_at", System.currentTimeMillis());
        db.insertWithOnConflict("music_saved_playlists", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
            return true;
                }

    public List<MusicModels.SavedPlaylist> getSavedPlaylists() {
        List<MusicModels.SavedPlaylist> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT browse_id, title, subtitle, thumb, item_type, saved_at "
                        + "FROM music_saved_playlists ORDER BY saved_at DESC", null);
        try {
            while (c.moveToNext()) {
                MusicModels.SavedPlaylist sp = new MusicModels.SavedPlaylist();
                sp.browseId = c.getString(0);
                sp.title = c.getString(1);
                sp.subtitle = c.getString(2);
                sp.thumb = c.getString(3);
                sp.itemType = c.getInt(4);
                sp.savedAt = c.getLong(5);
                out.add(sp);
                }
        } finally {
            c.close();
                }
        return out;
                }
                }
