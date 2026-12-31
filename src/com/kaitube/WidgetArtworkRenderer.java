package com.kaitube;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.LruCache;

/**
 * Compact, high-DPI procedural Canvas renderer for KaiTube's 12-Style Responsive Widget Suite.
 * Bitmap dimensions are tuned so 5-tier RemoteViews(Map<SizeF, RemoteViews>) payloads stay well
 * below Android's 1MB Binder transaction limit (preventing TransactionTooLargeException / "Can't load widget").
 */
public final class WidgetArtworkRenderer {

    private static final LruCache<String, Bitmap> PROCEDURAL_CACHE = new LruCache<>(48);

    private WidgetArtworkRenderer() {}

    private static Typeface loadFigtreeBold(Context ctx) {
        try {
            Typeface tf = ctx.getResources().getFont(R.font.figtree_variable);
            if (tf != null) return Typeface.create(tf, Typeface.BOLD);
        } catch (Throwable ignored) {}
        return Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
    }

    /**
     * Style 0 (Material You Expressive): Asymmetric leaf-clipped flagship music emblem.
     */
    public static Bitmap makeLeafMusicBadge(int sizePx, int gradStart, int gradEnd, int iconColor) {
        int s = Math.max(64, Math.min(128, sizePx));
        String key = "leaf|" + s + "|" + gradStart + "|" + gradEnd + "|" + iconColor;
        Bitmap cached = PROCEDURAL_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) return cached;

        Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);

        Path clip = new Path();
        float rBig = s * 0.50f;
        float rSmall = s * 0.20f;
        float[] radii = { rBig, rBig, rSmall, rSmall, rBig, rBig, rSmall, rSmall };
        clip.addRoundRect(new RectF(0, 0, s, s), radii, Path.Direction.CW);

        c.save();
        c.clipPath(clip);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setShader(new LinearGradient(0, 0, s, s, gradStart, gradEnd, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, s, s, bg);
        Paint topSheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        topSheen.setShader(new LinearGradient(0, 0, 0, s * 0.45f, 0x1EFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, s, s * 0.45f, topSheen);
        drawCleanMusicNote(c, s * 0.50f, s * 0.51f, s * 0.50f, iconColor);
        c.restore();

        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1.5f, s * 0.015f));
        rim.setColor(0x22FFFFFF);
        c.drawPath(clip, rim);

        PROCEDURAL_CACHE.put(key, out);
        return out;
    }

    private static void drawCleanMusicNote(Canvas c, float cx, float cy, float size, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);

        float left = cx - size * 0.40f;
        float right = cx + size * 0.40f;
        float top = cy - size * 0.46f;
        float bottom = cy + size * 0.44f;

        float headRx = size * 0.172f;
        float headRy = size * 0.128f;
        float stemW = Math.max(2.2f, size * 0.092f);

        float x1 = left + headRx;
        float y1 = bottom - headRy * 0.92f;
        float x2 = right - headRx * 0.85f;
        float y2 = bottom - headRy * 1.62f;

        float stem1X = x1 + headRx - stemW * 0.55f;
        float stem2X = x2 + headRx - stemW * 0.55f;
        float beamTop1Y = top + size * 0.13f;
        float beamTop2Y = top;
        float beamThick = size * 0.18f;

        Path beam = new Path();
        beam.moveTo(stem1X - stemW * 0.45f, beamTop1Y);
        beam.lineTo(stem2X + stemW * 0.55f, beamTop2Y);
        beam.lineTo(stem2X + stemW * 0.55f, beamTop2Y + beamThick);
        beam.lineTo(stem1X - stemW * 0.45f, beamTop1Y + beamThick);
        beam.close();
        c.drawPath(beam, p);

        c.drawRoundRect(new RectF(stem1X - stemW * 0.45f, beamTop1Y, stem1X + stemW * 0.55f, y1),
                stemW * 0.42f, stemW * 0.42f, p);
        c.drawRoundRect(new RectF(stem2X - stemW * 0.45f, beamTop2Y, stem2X + stemW * 0.55f, y2),
                stemW * 0.42f, stemW * 0.42f, p);

        c.save();
        c.rotate(-20f, x1, y1);
        c.drawOval(new RectF(x1 - headRx, y1 - headRy, x1 + headRx, y1 + headRy), p);
        c.restore();

        c.save();
        c.rotate(-20f, x2, y2);
        c.drawOval(new RectF(x2 - headRx, y2 - headRy, x2 + headRx, y2 + headRy), p);
        c.restore();
    }

    /**
     * Live 1%-resolution squiggly wave seekbar with vertical pill thumb (Style 0 & NT 3).
     * Compact 420x28 (~47KB) so multi-tier RemoteViews never exceed Binder limits.
     */
    public static Bitmap makeSquigglyProgress(float progress, int playedColor, int restColor) {
        int pct = Math.round(Math.max(0.02f, Math.min(0.98f, progress)) * 100f);
        String key = "wave3|" + pct + "|" + playedColor + "|" + restColor;
        Bitmap cached = PROCEDURAL_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) return cached;

        int w = 420;
        int h = 28;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);

        float stroke = 5.5f;
        float pad = 10f;
        float midY = h * 0.5f;
        float usableW = w - pad * 2f;
        float splitX = pad + usableW * (pct / 100f);

        Paint restPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        restPaint.setStyle(Paint.Style.STROKE);
        restPaint.setStrokeWidth(stroke);
        restPaint.setStrokeCap(Paint.Cap.ROUND);
        restPaint.setColor(restColor);
        if (splitX + 10f < w - pad) {
            c.drawLine(splitX + 10f, midY, w - pad, midY, restPaint);
        }

        Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        wavePaint.setStyle(Paint.Style.STROKE);
        wavePaint.setStrokeWidth(stroke);
        wavePaint.setStrokeCap(Paint.Cap.ROUND);
        wavePaint.setStrokeJoin(Paint.Join.ROUND);
        wavePaint.setColor(playedColor);

        Path wave = new Path();
        wave.moveTo(pad, midY);
        float halfWave = 22f;
        float amp = 6.5f;
        float x = pad;
        int dir = -1;
        while (x + halfWave <= splitX - 4f) {
            wave.quadTo(x + halfWave * 0.5f, midY + dir * amp, x + halfWave, midY);
            x += halfWave;
            dir = -dir;
        }
        if (splitX - 4f - x > 3f) {
            float rem = (splitX - 4f) - x;
            wave.quadTo(x + rem * 0.5f, midY + dir * (amp * (rem / halfWave)), splitX - 4f, midY);
        }
        c.drawPath(wave, wavePaint);

        Paint thumb = new Paint(Paint.ANTI_ALIAS_FLAG);
        thumb.setColor(playedColor);
        c.drawRoundRect(new RectF(splitX - 3.5f, midY - 10f, splitX + 3.5f, midY + 10f), 3.5f, 3.5f, thumb);

        PROCEDURAL_CACHE.put(key, out);
        return out;
    }

    /**
     * NT 1 (Big Type): Oversized Figtree ExtraBold 2-line tight-leading title.
     * Compact 360x128 (~184KB).
     */
    public static Bitmap makeBigTypeTitleBitmap(Context ctx, String rawTitle, int textColor) {
        String clean = (rawTitle == null || rawTitle.trim().isEmpty()) ? "KaiTube Music" : rawTitle.trim();
        String key = "nt1b|" + clean + "|" + textColor;
        Bitmap cached = PROCEDURAL_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) return cached;

        int w = 360;
        int h = 128;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setColor(textColor);
        p.setTypeface(loadFigtreeBold(ctx));
        p.setLetterSpacing(-0.04f);
        p.setTextSize(58f);

        String[] lines = wrapTwoLines(p, clean, w - 6f);
        if (lines.length == 2 && p.measureText(lines[1]) > w - 8f) {
            p.setTextSize(48f);
            lines = wrapTwoLines(p, clean, w - 6f);
        }

        Paint.FontMetrics fm = p.getFontMetrics();
        float lineH = (fm.descent - fm.ascent) * 0.90f;
        float y = -fm.ascent + 2f;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i] != null && !lines[i].isEmpty()) {
                c.drawText(lines[i], 0f, y + i * lineH, p);
            }
        }
        PROCEDURAL_CACHE.put(key, out);
        return out;
    }

    /**
     * NT 5 (Mega Play): Exact 12-petal scalloped flower/starburst Play/Pause button.
     * Compact 220x220 (~193KB).
     */
    public static Bitmap makeMegaPlayStarburst(boolean isPlaying, int bgColor, int iconColor) {
        String key = "nt5b|" + (isPlaying ? 1 : 0) + "|" + bgColor + "|" + iconColor;
        Bitmap cached = PROCEDURAL_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) return cached;

        int size = 220;
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        float cx = size * 0.5f;
        float cy = size * 0.5f;
        float baseR = size * 0.44f;
        float amp = size * 0.048f;
        int petals = 12;

        Path star = new Path();
        int steps = 120;
        for (int i = 0; i <= steps; i++) {
            double ang = (2.0 * Math.PI * i) / steps;
            float r = baseR + amp * (float) Math.cos(petals * ang);
            float x = cx + r * (float) Math.cos(ang);
            float y = cy + r * (float) Math.sin(ang);
            if (i == 0) star.moveTo(x, y);
            else star.lineTo(x, y);
        }
        star.close();

        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor(bgColor);
        c.drawPath(star, bg);

        Paint ic = new Paint(Paint.ANTI_ALIAS_FLAG);
        ic.setColor(iconColor);
        if (isPlaying) {
            float bw = size * 0.085f;
            float bh = size * 0.28f;
            float gap = size * 0.075f;
            c.drawRoundRect(new RectF(cx - gap * 0.5f - bw, cy - bh * 0.5f, cx - gap * 0.5f, cy + bh * 0.5f), 6f, 6f, ic);
            c.drawRoundRect(new RectF(cx + gap * 0.5f, cy - bh * 0.5f, cx + gap * 0.5f + bw, cy + bh * 0.5f), 6f, 6f, ic);
        } else {
            Path tri = new Path();
            float s = size * 0.16f;
            tri.moveTo(cx - s * 0.65f, cy - s);
            tri.lineTo(cx + s * 1.05f, cy);
            tri.lineTo(cx - s * 0.65f, cy + s);
            tri.close();
            ic.setStrokeJoin(Paint.Join.ROUND);
            c.drawPath(tri, ic);
        }

        PROCEDURAL_CACHE.put(key, out);
        return out;
    }

    /**
     * NT 7 (Progress Pill): Full-pill horizontal background split cleanly at live progress%.
     * Compact 280x72 (~80KB, 5 tiers = ~400KB total).
     */
    public static Bitmap makeProgressPillBg(float progress, int fillColor, int trackColor) {
        int pct = Math.round(Math.max(0.0f, Math.min(1.0f, progress)) * 100f);
        String key = "nt7b|" + pct + "|" + fillColor + "|" + trackColor;
        Bitmap cached = PROCEDURAL_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) return cached;

        int w = 280;
        int h = 72;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        float r = h * 0.5f;

        Path clip = new Path();
        clip.addRoundRect(new RectF(0, 0, w, h), r, r, Path.Direction.CW);
        c.save();
        c.clipPath(clip);

        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor(trackColor);
        c.drawRect(0, 0, w, h, bg);

        Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
        fg.setColor(fillColor);
        float splitX = w * (pct / 100f);
        if (splitX > 0f) {
            c.drawRect(0, 0, splitX, h, fg);
        }
        c.restore();

        PROCEDURAL_CACHE.put(key, out);
        return out;
    }

    /**
     * NT 12 (Volume): 10 ascending rounded bars showing real device media volume%.
     * Compact 360x100 (~144KB).
     */
    public static Bitmap makeVolumeBars(int volPct, int activeColor, int inactiveColor) {
        int lit = Math.max(0, Math.min(10, Math.round(volPct / 10f)));
        String key = "nt12b|" + lit + "|" + activeColor + "|" + inactiveColor;
        Bitmap cached = PROCEDURAL_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) return cached;

        int w = 360;
        int h = 100;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int count = 10;
        float gap = 7f;
        float barW = (w - gap * (count - 1)) / (float) count;

        for (int i = 0; i < count; i++) {
            float bh = h * (0.28f + 0.08f * i);
            float left = i * (barW + gap);
            p.setColor(i < lit ? activeColor : inactiveColor);
            c.drawRoundRect(new RectF(left, h - bh, left + barW, h), 10f, 10f, p);
        }
        PROCEDURAL_CACHE.put(key, out);
        return out;
    }

    /**
     * NT 18 (Arc): Semi-circular progress arc gauge + bold elapsed time & "of total".
     * Compact 320x166 (~212KB).
     */
    public static Bitmap makeArcGauge(Context ctx, float progress, String curTime, String durTime,
                                      int activeColor, int trackColor, int textColor) {
        int pct = Math.round(Math.max(0.0f, Math.min(1.0f, progress)) * 100f);
        String key = "nt18b|" + pct + "|" + curTime + "|" + durTime + "|" + activeColor + "|" + trackColor;
        Bitmap cached = PROCEDURAL_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) return cached;

        int w = 320;
        int h = 166;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);

        float stroke = 17f;
        float pad = 22f;
        RectF oval = new RectF(pad, pad, w - pad, (w - pad * 2f) + pad);

        Paint arcP = new Paint(Paint.ANTI_ALIAS_FLAG);
        arcP.setStyle(Paint.Style.STROKE);
        arcP.setStrokeWidth(stroke);
        arcP.setStrokeCap(Paint.Cap.ROUND);
        arcP.setColor(trackColor);
        c.drawArc(oval, 180f, 180f, false, arcP);

        arcP.setColor(activeColor);
        float sweep = 180f * (pct / 100f);
        if (sweep > 1f) {
            c.drawArc(oval, 180f, sweep, false, arcP);
        }

        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        tp.setTypeface(loadFigtreeBold(ctx));
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setColor(textColor);
        tp.setTextSize(46f);
        c.drawText(curTime != null ? curTime : "0:00", w * 0.5f, h - 34f, tp);

        tp.setTextSize(18f);
        tp.setColor((textColor & 0x00FFFFFF) | 0xBB000000);
        c.drawText("of " + (durTime != null ? durTime : "0:00"), w * 0.5f, h - 10f, tp);

        PROCEDURAL_CACHE.put(key, out);
        return out;
    }

    private static String ellipsize(Paint p, String text, float maxW) {
        if (p.measureText(text) <= maxW) return text;
        String ell = "…";
        int end = text.length();
        while (end > 1 && p.measureText(text.substring(0, end) + ell) > maxW) {
            end--;
        }
        return text.substring(0, end).trim() + ell;
    }

    private static String[] wrapTwoLines(Paint p, String text, float maxW) {
        if (p.measureText(text) <= maxW) return new String[]{ text };
        String[] words = text.split("\\s+");
        StringBuilder l1 = new StringBuilder();
        StringBuilder l2 = new StringBuilder();
        boolean onSecond = false;
        for (String w : words) {
            if (!onSecond) {
                String cand = l1.length() == 0 ? w : (l1 + " " + w);
                if (p.measureText(cand) <= maxW || l1.length() == 0) {
                    l1.setLength(0);
                    l1.append(cand);
                } else {
                    onSecond = true;
                    l2.append(w);
                }
            } else {
                if (l2.length() > 0) l2.append(" ");
                l2.append(w);
            }
        }
        String s1 = ellipsize(p, l1.toString(), maxW);
        String s2 = l2.length() > 0 ? ellipsize(p, l2.toString(), maxW) : "";
        return s2.isEmpty() ? new String[]{ s1 } : new String[]{ s1, s2 };
    }
}
