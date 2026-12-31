package com.kaitube;

import android.graphics.Color;

import java.util.Locale;

/**
 * Advanced Two-Stage Real-Time Mood-Adaptive Player UI Mapper (V2).
 *
 * Stage 1 (Instant on Track Load):
 *   Classifies track using bilingual metadata (Hindi/Bollywood 90s-2000s, Punjabi, Sufi/Qawwali,
 *   Ghazal, Romantic, Sad/Heartbreak, Lofi/Chill, Party/EDM/Club, Rap/Hip-Hop, Rock, Classical/Acoustic,
 *   Devotional, Indie/Pop) + artwork HSL warmth/vibrancy + track duration + synced lyrics availability,
 *   mapping meaningfully across ALL 12 player themes with anti-repeat memory.
 *
 * Stage 2 (Live Audio Confirmation ~2.8s into Playback):
 *   Refines the theme using real ExoPlayer PCM telemetry (bass ratio, vocal/mid ratio,
 *   spectral brightness, and rolling beat onset density) so heavy bass drops always trigger
 *   high-energy visual themes and soft vocal ballads highlight lyrics & atmospheric themes.
 */
public final class SongMoodThemeMapper {

    private static int lastPickedTheme = -1;

    private SongMoodThemeMapper() {}

    public static int pickTheme(MusicModels.Track track, int ambientColor) {
        return pickTheme(track, ambientColor, false);
    }

    public static int pickTheme(MusicModels.Track track, int ambientColor, boolean hasSyncedLyrics) {
        if (track == null) return MusicPlayerStylePrefs.THEME_CLASSIC;
        String title = track.title != null ? track.title : "";
        String artist = track.artist != null ? track.artist : "";
        String text = (title + " " + artist).toLowerCase(Locale.US);
        int hash = Math.abs((track.videoId != null && !track.videoId.isEmpty() ? track.videoId : text).hashCode());
        long durSec = track.durationSec;

        int chosen;

        // 1. Party / Club / EDM / DJ / Bhangra / Phonk / High-Energy Rap -> Studio Lighting or Spectrum Bars
        if (containsAny(text, "party", "club", "dj", "remix", "edm", "dance", "bass", "trap",
                "hip hop", "hip-hop", "rap", "bhangra", "electro", "techno", "rave", "mashup",
                "nach", "naach", "disco", "funk", "phonk", "workout", "gym", "hype", "badshah",
                "honey singh", "diljit", "karan aujla", "ap dhillon", "raftaar", "divine", "emiway",
                "sidhu moose", "mc stan", "krsna", "nucleya", "ritviz", "yo yo", "guru randhawa",
                "b praak remix", "dhol", "item song", "beats", "drop")) {
            chosen = pickNonRepeating(hash,
                    MusicPlayerStylePrefs.THEME_RETRO,
                    MusicPlayerStylePrefs.THEME_SPEC);
    }
        // 2. Sad / Heartbreak / Emotional / Dard / Bewafa -> Lyric Stage or Cinematic Wave
        else if (containsAny(text, "sad", "dard", "bewafa", "tuta", "toota", "aansu", "rona",
                "heartbreak", "broken", "judai", "judaai", "alvida", "tanha", "tanhai", "alone",
                "lonely", "cry", "tears", "pain", "hurt", "khamoshiyan", "hamari adhuri", "channa mereya",
                "agar tum saath", "phir bhi tumko", "b praak", "jaani", "darshan raval", "vishal mishra")) {
            chosen = hasSyncedLyrics
                    ? pickNonRepeating(hash, MusicPlayerStylePrefs.THEME_STAGE, MusicPlayerStylePrefs.THEME_CINE)
                    : pickNonRepeating(hash, MusicPlayerStylePrefs.THEME_CINE, MusicPlayerStylePrefs.THEME_STAGE);
    }
        // 3. 90s Retro / Golden Bollywood / Ghazal / Sufi / Qawwali / Classical / Unplugged -> Vinyl Disc or Sheet + Wave
        else if (containsAny(text, "90s", "80s", "70s", "old", "retro", "classic", "evergreen",
                "ghazal", "sufi", "qawwali", "unplugged", "acoustic", "classical", "raaga", "raga",
                "udit narayan", "kumar sanu", "alka yagnik", "kishore kumar", "lata mangeshkar",
                "mohammed rafi", "asha bhosle", "mukesh", "jagjit singh", "nusrat fateh", "rahat fateh",
                "sonu nigam", "shaan", "kk ", "k.k.", "mohit chauhan", "a.r. rahman", "ar rahman",
                "himesh", "tere naam", "ashiqui", "aashiqui", "ddlj", "sanam")) {
            chosen = pickNonRepeating(hash,
                    MusicPlayerStylePrefs.THEME_SLEEVE,
                    MusicPlayerStylePrefs.THEME_SHEET);
    }
        // 4. Lofi / Chill / Slowed & Reverb / Rain / Night / Instrumental / Study -> Arc Dial or Sheet + Wave
        else if (containsAny(text, "lofi", "lo-fi", "slowed", "reverb", "chill", "ambient",
                "sleep", "study", "rain", "midnight", "late night", "piano", "guitar", "flute",
                "violin", "instrumental", "bgm", "theme music", "ost", "soundtrack", "chillhop", "dreamy")) {
            chosen = pickNonRepeating(hash,
                    MusicPlayerStylePrefs.THEME_ARC,
                    MusicPlayerStylePrefs.THEME_SHEET);
    }
        // 5. Romantic / Love / Ishq / Pyaar / Mohabbat / Dil -> Gradient Glass or Blob Neumorph
        else if (containsAny(text, "love", "romantic", "ishq", "pyaar", "pyar", "mohabbat",
                "dil", "jaan", "sanam", "sajna", "saathiya", "humdum", "arijit", "atif aslam",
                "shreya ghoshal", "jubin nautiyal", "armaan malik", "ankit tiwari", "tulsi kumar",
                "palak muchhal", "sachin-jigar", "pritam", "mithoon", "amit trivedi", "shilpa rao")) {
            chosen = pickNonRepeating(hash,
                    MusicPlayerStylePrefs.THEME_GLASS,
                    MusicPlayerStylePrefs.THEME_BLOB,
                    MusicPlayerStylePrefs.THEME_CLASSIC);
    }
        // 6. Devotional / Bhakti / Spiritual / Bhajan / Mantra -> Classic Default or Gradient Glass
        else if (containsAny(text, "bhajan", "aarti", "mantra", "chalisa", "bhakti", "shiva",
                "krishna", "ram", "hanuman", "ganesh", "devotional", "kirtan", "stotra", "mahadev",
                "naat", "nasheed", "gospel", "worship")) {
            chosen = pickNonRepeating(hash,
                    MusicPlayerStylePrefs.THEME_CLASSIC,
                    MusicPlayerStylePrefs.THEME_GLASS);
    }
        // 7. Modern Pop / Indie / Rock / R&B / English / K-Pop / Afrobeat -> Card Stack or Bento Grid
        else if (containsAny(text, "pop", "indie", "rock", "metal", "r&b", "soul", "k-pop", "kpop",
                "bts", "blackpink", "taylor swift", "the weeknd", "weeknd", "drake", "billie eilish",
                "dua lipa", "ed sheeran", "justin bieber", "bruno mars", "coldplay", "imagine dragons",
                "anuv jain", "prateek kuhad", "zaeden", "when chai met toast", "local train", "coke studio")) {
            chosen = pickNonRepeating(hash,
                    MusicPlayerStylePrefs.THEME_CARDS,
                    MusicPlayerStylePrefs.THEME_BENTO,
                    MusicPlayerStylePrefs.THEME_ARC);
    }
        // 8. Intelligent Artwork Color + Duration + Lyrics Classifier (covers ALL 12 themes!)
        else {
            float[] hsv = new float[3];
            Color.colorToHSV(ambientColor, hsv);
            float hue = hsv[0];
            float sat = hsv[1];
            float val = hsv[2];

            if (hasSyncedLyrics && durSec > 260) {
            chosen = pickNonRepeating(hash,
                        MusicPlayerStylePrefs.THEME_STAGE,
                        MusicPlayerStylePrefs.THEME_CINE);
            } else if (sat > 0.62f && val > 0.32f) {
                // High-energy saturated cover art
                if (hue < 35f || hue > 300f) {
            chosen = pickNonRepeating(hash,
                    MusicPlayerStylePrefs.THEME_RETRO,
                            MusicPlayerStylePrefs.THEME_SPEC,
                            MusicPlayerStylePrefs.THEME_CARDS);
                } else {
            chosen = pickNonRepeating(hash,
                    MusicPlayerStylePrefs.THEME_BENTO,
                    MusicPlayerStylePrefs.THEME_GLASS,
                            MusicPlayerStylePrefs.THEME_BLOB);
    }
            } else if (durSec > 320) {
                // Long classic/ballad track
            chosen = pickNonRepeating(hash,
                    MusicPlayerStylePrefs.THEME_SLEEVE,
                        MusicPlayerStylePrefs.THEME_CINE,
                    MusicPlayerStylePrefs.THEME_SHEET);
            } else if (durSec > 0 && durSec < 180) {
                // Short punchy modern track
            chosen = pickNonRepeating(hash,
                    MusicPlayerStylePrefs.THEME_BENTO,
                    MusicPlayerStylePrefs.THEME_ARC,
                    MusicPlayerStylePrefs.THEME_SPEC);
            } else if (hue >= 190f && hue <= 290f) {
                // Cool midnight/blue/purple palette
            chosen = pickNonRepeating(hash,
                    MusicPlayerStylePrefs.THEME_GLASS,
                    MusicPlayerStylePrefs.THEME_ARC,
                    MusicPlayerStylePrefs.THEME_SHEET);
                } else {
                // Warm/neutral balanced palette
            chosen = pickNonRepeating(hash,
                    MusicPlayerStylePrefs.THEME_CLASSIC,
                    MusicPlayerStylePrefs.THEME_CARDS,
                            MusicPlayerStylePrefs.THEME_BLOB);
    }
    }

        lastPickedTheme = chosen;
        return chosen;
    }

/**
     * Stage 2: Real-Time Audio Refinement (~2.8s after playback starts).
     * Uses real ExoPlayer PCM bass ratio, vocal/mid presence, brightness, and beat density
     * to upgrade calm themes when heavy beats hit, or highlight lyrics for soft vocal ballads.
 */
    public static int refineWithLiveAudio(int currentTheme,
                                          float bassRatio,
                                          float vocalMidRatio,
                                          float brightness,
                                          float beatDensity,
                                          boolean hasSyncedLyrics) {
        // Heavy bass + dense kick beats -> upgrade to Studio Lighting or Spectrum Bars
        if (bassRatio > 0.44f && beatDensity > 0.34f) {
            if (currentTheme != MusicPlayerStylePrefs.THEME_RETRO
                    && currentTheme != MusicPlayerStylePrefs.THEME_SPEC) {
                int upgraded = (brightness > 0.28f || lastPickedTheme == MusicPlayerStylePrefs.THEME_SPEC)
                        ? MusicPlayerStylePrefs.THEME_RETRO
                        : MusicPlayerStylePrefs.THEME_SPEC;
                lastPickedTheme = upgraded;
                return upgraded;
    }
            return currentTheme;
    }
        // Ultra-calm vocal ballad with synced lyrics -> refine to Lyric Stage or Cinematic Wave
        if (beatDensity < 0.12f && vocalMidRatio > 0.42f && hasSyncedLyrics) {
            if (currentTheme == MusicPlayerStylePrefs.THEME_RETRO
                    || currentTheme == MusicPlayerStylePrefs.THEME_SPEC
                    || currentTheme == MusicPlayerStylePrefs.THEME_BENTO) {
                int refined = (lastPickedTheme == MusicPlayerStylePrefs.THEME_STAGE)
                        ? MusicPlayerStylePrefs.THEME_CINE
                        : MusicPlayerStylePrefs.THEME_STAGE;
                lastPickedTheme = refined;
                return refined;
    }
    }
            return currentTheme;
    }

    private static int pickNonRepeating(int hash, int... candidates) {
        if (candidates == null || candidates.length == 0) return MusicPlayerStylePrefs.THEME_CLASSIC;
        int start = hash % candidates.length;
        int first = candidates[start];
        if (first != lastPickedTheme || candidates.length == 1) {
            return first;
    }
        return candidates[(start + 1) % candidates.length];
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) return true;
    }
        return false;
    }
    }
