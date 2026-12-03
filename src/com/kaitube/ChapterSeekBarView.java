package com.kaitube;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Custom Canvas seek bar with segmented chapter notches, grey buffer range,
 * accent played bar, and glowing scrub thumb (matching Screens 11 & 18).
 */
public class ChapterSeekBarView extends View {

    public interface SeekListener {
        void onSeek(long targetMs);
    }

    public interface OnSeekListener {
        void onSeekTo(long posMs);
    }

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bufPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint playPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint notchPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final List<Long> chapterStartsMs = new ArrayList<>();
    private long durationMs = 1L;
    private long positionMs = 0L;
    private long bufferedMs = 0L;
    private boolean dragging = false;
    private SeekListener seekListener;

    public ChapterSeekBarView(Context ctx) {
        super(ctx);
        trackPaint.setColor(0x4DFFFFFF);
        bufPaint.setColor(0x77FFFFFF);
        notchPaint.setColor(0xFF000000);
        int accent = ThemeManager.accent(ctx);
        playPaint.setColor(accent);
        thumbPaint.setColor(accent);
        glowPaint.setColor(ThemeManager.withAlpha(accent, 75));
    }

    public void setSeekListener(SeekListener l) {
        this.seekListener = l;
    }

    public void setOnSeekListener(final OnSeekListener l) {
        this.seekListener = l == null ? null : new SeekListener() {
            @Override
            public void onSeek(long targetMs) {
                l.onSeekTo(targetMs);
            }
        };
    }

    public void setAccentColor(int accent) {
        playPaint.setColor(accent);
        thumbPaint.setColor(accent);
        glowPaint.setColor(ThemeManager.withAlpha(accent, 75));
        invalidate();
    }

    public void setChapters(List<KaiTubeModels.ChapterItem> chapters) {
        chapterStartsMs.clear();
        if (chapters != null) {
            for (KaiTubeModels.ChapterItem c : chapters) {
                if (c.startSec > 0) {
                    chapterStartsMs.add(c.startSec * 1000L);
                }
            }
        }
        invalidate();
    }

    public void updateProgress(long pos, long buf, long dur) {
        if (dragging) return;
        this.positionMs = Math.max(0L, pos);
        this.bufferedMs = Math.max(0L, buf);
        this.durationMs = Math.max(1L, dur);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float pad = UiKit.dp(getContext(), 8);
        float usableW = Math.max(1f, w - pad * 2f);
        float cy = h * 0.5f;
        float barH = UiKit.dp(getContext(), dragging ? 5f : 3.2f);
        float top = cy - barH * 0.5f;
        float bot = cy + barH * 0.5f;

        float playFrac = Math.min(1f, Math.max(0f, positionMs / (float) durationMs));
        float bufFrac = Math.min(1f, Math.max(0f, bufferedMs / (float) durationMs));

        canvas.drawRoundRect(pad, top, pad + usableW, bot, barH, barH, trackPaint);
        canvas.drawRoundRect(pad, top, pad + usableW * bufFrac, bot, barH, barH, bufPaint);
        canvas.drawRoundRect(pad, top, pad + usableW * playFrac, bot, barH, barH, playPaint);

        // Chapter notches
        float notchW = UiKit.dp(getContext(), 2f);
        for (Long ms : chapterStartsMs) {
            float f = ms / (float) durationMs;
            if (f > 0.02f && f < 0.98f) {
                float x = pad + usableW * f;
                canvas.drawRect(x - notchW * 0.5f, top - 1f, x + notchW * 0.5f, bot + 1f, notchPaint);
            }
        }

        // Thumb + glow
        float thumbX = pad + usableW * playFrac;
        float r = UiKit.dp(getContext(), dragging ? 7f : 5.5f);
        canvas.drawCircle(thumbX, cy, r * 1.7f, glowPaint);
        canvas.drawCircle(thumbX, cy, r, thumbPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float pad = UiKit.dp(getContext(), 8);
        float usableW = Math.max(1f, getWidth() - pad * 2f);
        float frac = Math.min(1f, Math.max(0f, (event.getX() - pad) / usableW));
        long target = (long) (frac * durationMs);

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                positionMs = target;
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                positionMs = target;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                positionMs = target;
                if (seekListener != null) {
                    seekListener.onSeek(target);
                }
                invalidate();
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }
}
