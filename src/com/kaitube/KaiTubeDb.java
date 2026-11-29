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
    private static final int DB_VERSION = 1;
    private static volatile KaiTubeDb instance;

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
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // v1 schema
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

    public List<KaiTubeModels.PlaylistData> getPlaylists() {
        List<KaiTubeModels.PlaylistData> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT p.id, p.name, COUNT(i.id), MAX(i.thumb) FROM playlists p "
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

    // ---- Backup JSON Export ----
    public String exportBackupJson() {
        try {
            JSONObject root = new JSONObject();
            JSONArray subs = new JSONArray();
            for (KaiTubeModels.ChannelData ch : getSubscriptions()) {
                JSONObject o = new JSONObject();
                o.put("url", ch.url);
                o.put("name", ch.name);
                o.put("avatar", ch.avatarUrl);
                subs.put(o);
            }
            root.put("subscriptions", subs);
            JSONArray ints = new JSONArray(getInterests());
            root.put("interests", ints);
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
            JSONArray pls = root.optJSONArray("playlists");
            if (pls != null) {
                for (int i = 0; i < pls.length(); i++) {
                    JSONObject o = pls.optJSONObject(i);
                    if (o == null) continue;
                    String name = o.optString("name", "");
                    if (!name.isEmpty()) {
                        createPlaylist(name);
                        restored++;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return restored;
    }
}
