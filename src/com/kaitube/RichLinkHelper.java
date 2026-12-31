package com.kaitube;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.text.Html;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.URLSpan;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns plain text or NewPipe HTML in Comments, Replies, Video Descriptions, and Channel About
 * into rich interactive text:
 * - HTML <a href="..."> links (preserving full target URL even when display text is shortened)
 * - Plain URLs (https://..., www...., youtu.be/...) -> YouTube links open inside KaiTube, others in browser
 * - Timestamps (0:45, 02:35, 1:05:10) -> seeks active video directly
 * - Hashtags (#topic) -> opens KaiTube Search for that topic
 * - Handles (@channel) -> opens ChannelActivity inside KaiTube
 */
public final class RichLinkHelper {

    private RichLinkHelper() {}

    public interface OnTimestampClickListener {
        void onTimestampClick(long seconds, String label);
    }

    private static final Pattern URL_PATTERN = Pattern.compile(
            "(?i)\\b((?:https?://|www\\.|youtu\\.be/|youtube\\.com/)[^\\s<>\"'\\)\\]]+)");
    private static final Pattern TIMESTAMP_PATTERN = Pattern.compile(
            "(?<![\\w:/])(?:(\\d{1,2}):)?(\\d{1,2}):(\\d{2})(?![\\w:])");
    private static final Pattern HASHTAG_PATTERN = Pattern.compile(
            "(?<![\\w/])(#[\\p{L}\\p{N}_]{2,40})");
    private static final Pattern HANDLE_PATTERN = Pattern.compile(
            "(?<![\\w/])(@[a-zA-Z0-9._-]{3,32})");

    private static final Pattern YT_VIDEO_ID_PATTERN = Pattern.compile(
            "(?i)(?:youtu\\.be/|youtube\\.com/(?:watch\\?[^\\s]*?v=|shorts/|live/|embed/))([a-zA-Z0-9_-]{11})");

    public static void apply(
            final Context ctx,
            TextView tv,
            String rawText,
            final OnTimestampClickListener tsListener,
            final Runnable onNavigateAway) {
        if (tv == null) return;
        if (rawText == null || rawText.isEmpty()) {
            tv.setText("");
            return;
        }

        final int accent = ThemeManager.accent(ctx);
        SpannableStringBuilder sb;
        List<int[]> occupied = new ArrayList<int[]>();

        // 0. If NewPipe returned HTML (anchors, <br>, entities), parse with Html.fromHtml to preserve full href URLs
        boolean looksHtml = rawText.indexOf('<') >= 0 || rawText.indexOf('&') >= 0;
        if (looksHtml) {
            try {
                Spanned parsed = Html.fromHtml(rawText, Html.FROM_HTML_MODE_LEGACY);
                sb = new SpannableStringBuilder(parsed);
                trimEdgeWhitespace(sb);
                URLSpan[] urlSpans = sb.getSpans(0, sb.length(), URLSpan.class);
                for (int i = 0; i < urlSpans.length; i++) {
                    URLSpan us = urlSpans[i];
                    int start = sb.getSpanStart(us);
                    int end = sb.getSpanEnd(us);
                    String href = us.getURL();
                    sb.removeSpan(us);
                    if (start < 0 || end <= start || href == null || href.isEmpty()) continue;

                    final String display = sb.subSequence(start, end).toString().trim();
                    final long parsedTs = tsListener != null ? parseExactTimestamp(display) : -1L;

                    occupied.add(new int[]{start, end});
                    if (parsedTs >= 0L) {
                        sb.setSpan(new ClickableSpan() {
                            @Override
                            public void onClick(View widget) {
                                tsListener.onTimestampClick(parsedTs, display);
                            }

                            @Override
                            public void updateDrawState(TextPaint ds) {
                                ds.setColor(accent);
                                ds.setUnderlineText(false);
                                ds.setFakeBoldText(true);
                            }
                        }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    } else if (display.startsWith("#") && display.length() > 1) {
                        sb.setSpan(new ClickableSpan() {
                            @Override
                            public void onClick(View widget) {
                                if (onNavigateAway != null) onNavigateAway.run();
                                openHashtagSearch(ctx, display);
                            }

                            @Override
                            public void updateDrawState(TextPaint ds) {
                                ds.setColor(accent);
                                ds.setUnderlineText(false);
                            }
                        }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    } else {
                        final String targetUrl = normalizeUrl(href);
                        sb.setSpan(new ClickableSpan() {
                            @Override
                            public void onClick(View widget) {
                                if (onNavigateAway != null) onNavigateAway.run();
                                openUrlSmart(ctx, targetUrl);
                            }

                            @Override
                            public void updateDrawState(TextPaint ds) {
                                ds.setColor(accent);
                                ds.setUnderlineText(true);
                            }
                        }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                }
            } catch (Throwable t) {
                sb = new SpannableStringBuilder(rawText.trim());
            }
        } else {
            sb = new SpannableStringBuilder(rawText.trim());
        }

        String text = sb.toString();
        if (text.isEmpty()) {
            tv.setText("");
            return;
        }

        // 1. Plain-text URLs (highest regex priority so timestamps/hashtags inside URLs are never split)
        Matcher urlM = URL_PATTERN.matcher(text);
        while (urlM.find()) {
            int start = urlM.start(1);
            int end = trimTrailingPunctuation(text, start, urlM.end(1));
            if (end <= start || overlaps(occupied, start, end)) continue;
            occupied.add(new int[]{start, end});
            final String fullUrl = normalizeUrl(text.substring(start, end));
            sb.setSpan(new ClickableSpan() {
                @Override
                public void onClick(View widget) {
                    if (onNavigateAway != null) onNavigateAway.run();
                    openUrlSmart(ctx, fullUrl);
                }

                @Override
                public void updateDrawState(TextPaint ds) {
                    ds.setColor(accent);
                    ds.setUnderlineText(true);
                }
            }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        // 2. Timestamps (e.g. 0:45, 02:35, 1:05:10)
        if (tsListener != null) {
            Matcher tsM = TIMESTAMP_PATTERN.matcher(text);
            while (tsM.find()) {
                int start = tsM.start();
                int end = tsM.end();
                if (overlaps(occupied, start, end)) continue;
                try {
                    int hh = tsM.group(1) != null ? Integer.parseInt(tsM.group(1)) : 0;
                    int mm = Integer.parseInt(tsM.group(2));
                    int ss = Integer.parseInt(tsM.group(3));
                    if (ss >= 60 || (tsM.group(1) != null && mm >= 60)) continue;
                    final long sec = hh * 3600L + mm * 60L + ss;
                    final String label = tsM.group(0);
                    occupied.add(new int[]{start, end});
                    sb.setSpan(new ClickableSpan() {
                        @Override
                        public void onClick(View widget) {
                            tsListener.onTimestampClick(sec, label);
                        }

                        @Override
                        public void updateDrawState(TextPaint ds) {
                            ds.setColor(accent);
                            ds.setUnderlineText(false);
                            ds.setFakeBoldText(true);
                        }
                    }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } catch (NumberFormatException ignored) {
                }
            }
        }

        // 3. Hashtags (#topic)
        Matcher hashM = HASHTAG_PATTERN.matcher(text);
        while (hashM.find()) {
            int start = hashM.start(1);
            int end = hashM.end(1);
            if (overlaps(occupied, start, end)) continue;
            occupied.add(new int[]{start, end});
            final String tag = hashM.group(1);
            sb.setSpan(new ClickableSpan() {
                @Override
                public void onClick(View widget) {
                    if (onNavigateAway != null) onNavigateAway.run();
                    openHashtagSearch(ctx, tag);
                }

                @Override
                public void updateDrawState(TextPaint ds) {
                    ds.setColor(accent);
                    ds.setUnderlineText(false);
                }
            }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        // 4. Channel handles (@username)
        Matcher handleM = HANDLE_PATTERN.matcher(text);
        while (handleM.find()) {
            int start = handleM.start(1);
            int end = handleM.end(1);
            if (overlaps(occupied, start, end)) continue;
            occupied.add(new int[]{start, end});
            final String handle = handleM.group(1);
            sb.setSpan(new ClickableSpan() {
                @Override
                public void onClick(View widget) {
                    if (onNavigateAway != null) onNavigateAway.run();
                    VideoCardBuilder.openChannel(ctx, "https://www.youtube.com/" + handle, handle);
                }

                @Override
                public void updateDrawState(TextPaint ds) {
                    ds.setColor(accent);
                    ds.setUnderlineText(false);
                }
            }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        tv.setText(sb);
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        tv.setHighlightColor(Color.TRANSPARENT);
    }

    private static void trimEdgeWhitespace(SpannableStringBuilder sb) {
        int start = 0;
        int len = sb.length();
        while (start < len && isTrimChar(sb.charAt(start))) start++;
        if (start > 0) sb.delete(0, start);
        int end = sb.length();
        while (end > 0 && isTrimChar(sb.charAt(end - 1))) end--;
        if (end < sb.length()) sb.delete(end, sb.length());
    }

    private static boolean isTrimChar(char c) {
        return Character.isWhitespace(c) || c == '\u00A0';
    }

    private static long parseExactTimestamp(String text) {
        if (text == null || text.isEmpty()) return -1L;
        Matcher m = TIMESTAMP_PATTERN.matcher(text);
        if (!m.matches()) return -1L;
        try {
            int hh = m.group(1) != null ? Integer.parseInt(m.group(1)) : 0;
            int mm = Integer.parseInt(m.group(2));
            int ss = Integer.parseInt(m.group(3));
            if (ss >= 60 || (m.group(1) != null && mm >= 60)) return -1L;
            return hh * 3600L + mm * 60L + ss;
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    private static String normalizeUrl(String raw) {
        String u = raw.trim();
        if (u.startsWith("/")) return "https://www.youtube.com" + u;
        String lower = u.toLowerCase();
        if (lower.startsWith("http://") || lower.startsWith("https://")) return u;
        return "https://" + u;
    }

    private static int trimTrailingPunctuation(String text, int start, int end) {
        while (end > start) {
            char ch = text.charAt(end - 1);
            if (ch == '.' || ch == ',' || ch == ';' || ch == ':' || ch == '!' || ch == '?' || ch == ')' || ch == ']') {
                end--;
            } else {
                break;
            }
        }
        return end;
    }

    private static boolean overlaps(List<int[]> occupied, int start, int end) {
        for (int i = 0; i < occupied.size(); i++) {
            int[] r = occupied.get(i);
            if (start < r[1] && end > r[0]) return true;
        }
        return false;
    }

    public static void openUrlSmart(Context ctx, String url) {
        if (ctx == null || url == null || url.isEmpty()) return;
        String lower = url.toLowerCase();

        // 1. YouTube playlist link -> open inside PlaylistActivity
        if ((lower.contains("youtube.com/playlist") || lower.contains("music.youtube.com/playlist"))
                && lower.contains("list=")) {
            VideoCardBuilder.openRemotePlaylist(ctx, url, "Playlist");
            return;
        }

        // 2. YouTube video / shorts / live link -> open inside PlayerActivity
        Matcher vm = YT_VIDEO_ID_PATTERN.matcher(url);
        if (vm.find()) {
            String vid = vm.group(1);
            KaiTubeModels.VideoItem vi = new KaiTubeModels.VideoItem();
            vi.id = vid;
            vi.url = "https://www.youtube.com/watch?v=" + vid;
            vi.title = "Loading video...";
            vi.thumbnailUrl = "https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg";
            VideoCardBuilder.openPlayer(ctx, vi);
            return;
        }

        // 3. YouTube channel link -> open inside ChannelActivity
        if (lower.contains("youtube.com/@") || lower.contains("youtube.com/channel/")
                || lower.contains("youtube.com/c/")) {
            VideoCardBuilder.openChannel(ctx, url, "Channel");
            return;
        }

        // 4. External browser
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            if (!(ctx instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
        } catch (Throwable t) {
            Toast.makeText(ctx, "Cannot open link", Toast.LENGTH_SHORT).show();
        }
    }

    private static void openHashtagSearch(Context ctx, String tag) {
        if (ctx == null || tag == null || tag.isEmpty()) return;
        try {
            Intent i = new Intent(ctx, MainActivity.class);
            i.putExtra(MainActivity.EXTRA_SEARCH_QUERY, tag);
            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            if (!(ctx instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(ctx, "Search: " + tag, Toast.LENGTH_SHORT).show();
        }
    }
}
