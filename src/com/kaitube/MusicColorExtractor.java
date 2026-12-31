package com.kaitube;

import android.graphics.Bitmap;
import android.graphics.Color;

/**
 * Fast, zero-dependency dominant color extractor for Music Player ambient gradients
 * and Floating Mini-Bar tinting (pure Android Bitmap + HSV saturation scoring).
 */
public final class MusicColorExtractor {

    private MusicColorExtractor() {}

/**
     * Extracts a rich, dark-canvas-friendly accent color from album artwork.
     * Never returns muddy grey or blinding neon white.
 */
    public static int extractAmbientColor(Bitmap bmp, int fallbackColor) {
        if (bmp == null || bmp.isRecycled()) return fallbackColor;
        try {
            Bitmap small = Bitmap.createScaledBitmap(bmp, 24, 24, true);
            float[] hsv = new float[3];
            long bestScore = -1;
            int bestColor = fallbackColor;

            long rSum = 0, gSum = 0, bSum = 0, count = 0;

            for (int y = 2; y < 22; y++) {
                for (int x = 2; x < 22; x++) {
                    int px = small.getPixel(x, y);
                    int r = Color.red(px);
                    int g = Color.green(px);
                    int b = Color.blue(px);
                    rSum += r;
                    gSum += g;
                    bSum += b;
                    count++;

                    Color.RGBToHSV(r, g, b, hsv);
                    float sat = hsv[1];
                    float val = hsv[2];
                    if (val < 0.14f || val > 0.96f) continue;

                    // Prefer vibrant, mid-bright artwork hues
                    long score = (long) (sat * 1000f + (1f - Math.abs(val - 0.58f)) * 400f);
                    if (score > bestScore) {
                        bestScore = score;
                        bestColor = px;
                    }
                    }
                    }
            if (small != bmp) small.recycle();

            int chosen = bestScore > 250 ? bestColor
                    : (count > 0 ? Color.rgb((int) (rSum / count), (int) (gSum / count), (int) (bSum / count))
                    : fallbackColor);

            // Clamp HSV so the ambient backdrop always looks luxurious and readable
            Color.RGBToHSV(Color.red(chosen), Color.green(chosen), Color.blue(chosen), hsv);
            hsv[1] = Math.min(0.72f, Math.max(0.28f, hsv[1]));
            hsv[2] = Math.min(0.46f, Math.max(0.20f, hsv[2]));
            return Color.HSVToColor(hsv);
        } catch (Throwable ignored) {
            return fallbackColor;
                    }
                    }

/**
     * Extracts a vibrant, high-contrast UI accent color from album artwork for
     * Dynamic Song Accent mode (SeekBar, Play/Pause, Like, Download Ring, Lyrics, Chips).
     * Automatically tunes luminance for Dark vs Light canvas so controls stay crisp & readable.
 */
    public static int extractVibrantAccent(Bitmap bmp, int fallbackColor, boolean lightCanvas) {
        if (bmp == null || bmp.isRecycled()) return fallbackColor;
        try {
            Bitmap small = Bitmap.createScaledBitmap(bmp, 24, 24, true);
            float[] hsv = new float[3];
            long bestScore = -1;
            int bestColor = fallbackColor;
            for (int y = 2; y < 22; y++) {
                for (int x = 2; x < 22; x++) {
                    int px = small.getPixel(x, y);
                    Color.RGBToHSV(Color.red(px), Color.green(px), Color.blue(px), hsv);
                    float sat = hsv[1];
                    float val = hsv[2];
                    if (sat < 0.16f || val < 0.14f || val > 0.97f) continue;
                    long score = (long) (sat * 1200f + (1f - Math.abs(val - 0.62f)) * 350f);
                    if (score > bestScore) {
                        bestScore = score;
                        bestColor = px;
                    }
                    }
                    }
            if (small != bmp) small.recycle();
            if (bestScore < 200) return fallbackColor;

            Color.RGBToHSV(Color.red(bestColor), Color.green(bestColor), Color.blue(bestColor), hsv);
            if (lightCanvas) {
                hsv[1] = Math.min(0.92f, Math.max(0.60f, hsv[1]));
                hsv[2] = Math.min(0.60f, Math.max(0.42f, hsv[2]));
            } else {
                hsv[1] = Math.min(0.88f, Math.max(0.52f, hsv[1]));
                hsv[2] = Math.min(0.96f, Math.max(0.80f, hsv[2]));
                    }
            return Color.HSVToColor(hsv);
        } catch (Throwable ignored) {
            return fallbackColor;
                    }
                    }

    /** Darker shade for the bottom half of the Music Player gradient. */
    public static int deepenColor(int color, float factor) {
        int r = Math.round(Color.red(color) * factor);
        int g = Math.round(Color.green(color) * factor);
        int b = Math.round(Color.blue(color) * factor);
        return Color.rgb(Math.max(8, r), Math.max(9, g), Math.max(12, b));
                    }
                    }
