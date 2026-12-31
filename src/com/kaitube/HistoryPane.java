package com.kaitube;

import android.content.Intent;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * In-window Single-Activity Pane for Watch History (Top 200) with live search,
 * single-item remove, and Clear all.
 */
public class HistoryPane extends AppPane {

    private static final int HISTORY_PAGE_SIZE = 25;
    private LinearLayout listBox;
    private LinearLayout footerWrap;
    private final List<KaiTubeModels.VideoItem> allHistory = new ArrayList<>();
    private final List<KaiTubeModels.VideoItem> filteredHistory = new ArrayList<>();
    private String searchQuery = "";
    private int visibleLimit = HISTORY_PAGE_SIZE;
    private int renderedCount = 0;
    private boolean skipFirstResume = true;

    public HistoryPane(MainActivity act, Intent args) {
        super(act, args);
    }

    @Override
    public View onCreateView() {
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ThemeManager.bgColor(act));
        root.setClickable(true);
        root.setFocusable(true);

        TextView clearAll = UiKit.pillButton(act, "Clear all", false);
        clearAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                KaiTubeDb.get(act).clearHistory();
                allHistory.clear();
                renderHistory();
                Toast.makeText(act, "Watch history cleared", Toast.LENGTH_SHORT).show();
            }
        });
        root.addView(UiKit.subScreenHeader(act, "Watch history", clearAll));

        // Live history search bar
        LinearLayout searchField = new LinearLayout(act);
        searchField.setOrientation(LinearLayout.HORIZONTAL);
        searchField.setGravity(Gravity.CENTER_VERTICAL);
        searchField.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(act), UiKit.dp(act, 12),
                1, ThemeManager.lineColor(act)));
        searchField.setPadding(UiKit.dp(act, 12), 0, UiKit.dp(act, 8), 0);
        LinearLayout.LayoutParams sflp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(act, 42));
        sflp.setMargins(UiKit.dp(act, 14), UiKit.dp(act, 4), UiKit.dp(act, 14), UiKit.dp(act, 10));
        searchField.setLayoutParams(sflp);
        searchField.addView(UiKit.iconView(act, R.drawable.ic_search, 17, ThemeManager.textMuted(act)));

        final EditText input = new EditText(act);
        input.setHint("Search watch history");
        input.setHintTextColor(ThemeManager.textMuted(act));
        input.setTextColor(ThemeManager.textPrimary(act));
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        input.setTypeface(UiKit.fontRegular(act));
        input.setSingleLine(true);
        input.setBackground(null);
        input.setPadding(UiKit.dp(act, 10), 0, UiKit.dp(act, 6), 0);
        input.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim().toLowerCase(Locale.ENGLISH) : "";
                visibleLimit = HISTORY_PAGE_SIZE;
                renderHistory();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        searchField.addView(input);
        root.addView(searchField);

        ScrollView sv = new ScrollView(act);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout scrollCol = new LinearLayout(act);
        scrollCol.setOrientation(LinearLayout.VERTICAL);
        scrollCol.setPadding(0, 0, 0, UiKit.dp(act, 96));
        listBox = new LinearLayout(act);
        listBox.setOrientation(LinearLayout.VERTICAL);
        scrollCol.addView(listBox);
        footerWrap = new LinearLayout(act);
        footerWrap.setOrientation(LinearLayout.VERTICAL);
        footerWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        footerWrap.setPadding(UiKit.dp(act, 16), UiKit.dp(act, 10), UiKit.dp(act, 16), UiKit.dp(act, 8));
        scrollCol.addView(footerWrap);
        sv.addView(scrollCol);
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        reloadFromDb();
        return root;
    }

    private void reloadFromDb() {
        if (isPaneDead() || listBox == null) return;
        allHistory.clear();
        allHistory.addAll(KaiTubeDb.get(act).getHistory(200));
        renderHistory();
    }

    private void renderHistory() {
        if (isPaneDead() || listBox == null) return;
        listBox.removeAllViews();
        if (footerWrap != null) footerWrap.removeAllViews();
        filteredHistory.clear();
        renderedCount = 0;

        for (KaiTubeModels.VideoItem item : allHistory) {
            if (!searchQuery.isEmpty()) {
                String hay = ((item.title != null ? item.title : "") + " "
                        + (item.channelName != null ? item.channelName : "")).toLowerCase(Locale.ENGLISH);
                if (!hay.contains(searchQuery)) continue;
            }
            filteredHistory.add(item);
        }

        if (filteredHistory.isEmpty()) {
            TextView empty = UiKit.label(act,
                    searchQuery.isEmpty() ? "No watch history yet." : "No matching history items.",
                    13.5f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(act, 24), UiKit.dp(act, 60), UiKit.dp(act, 24), 0);
            listBox.addView(empty);
            return;
        }
        appendNextBatch();
    }

    private void appendNextBatch() {
        if (isPaneDead() || listBox == null) return;
        if (footerWrap != null) footerWrap.removeAllViews();
        int target = Math.min(filteredHistory.size(), visibleLimit);
        for (int i = renderedCount; i < target; i++) {
            final KaiTubeModels.VideoItem item = filteredHistory.get(i);
            LinearLayout rowWrap = new LinearLayout(act);
            rowWrap.setOrientation(LinearLayout.HORIZONTAL);
            rowWrap.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout card = VideoCardBuilder.compactRow(act, item, 0, new VideoCardBuilder.VideoActions() {
                @Override
                public void onPlay(KaiTubeModels.VideoItem v) {
                    VideoCardBuilder.openPlayer(act, v);
                }

                @Override
                public void onMore(KaiTubeModels.VideoItem v) {
                    KaiTubeDb.get(act).deleteHistoryItem(v.id);
                    reloadFromDb();
                    Toast.makeText(act, "Removed from history", Toast.LENGTH_SHORT).show();
                }

                @Override
                public void onChannel(KaiTubeModels.VideoItem v) {
                    VideoCardBuilder.openChannel(act, v.channelUrl, v.channelName);
                }
            });
            card.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            rowWrap.addView(card);

            ImageView delBtn = UiKit.iconButton(act, R.drawable.ic_close, 16, 36,
                    ThemeManager.textMuted(act), new Runnable() {
                        @Override
                        public void run() {
                            KaiTubeDb.get(act).deleteHistoryItem(item.id);
                            reloadFromDb();
                        }
                    });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(UiKit.dp(act, 36), UiKit.dp(act, 36));
            dlp.setMarginEnd(UiKit.dp(act, 6));
            rowWrap.addView(delBtn, dlp);

            listBox.addView(rowWrap);
        }
        renderedCount = target;

        if (footerWrap != null) {
            int remaining = filteredHistory.size() - renderedCount;
            if (remaining > 0) {
                int nextChunk = Math.min(HISTORY_PAGE_SIZE, remaining);
                LinearLayout loadMoreBtn = UiKit.actionPill(act, R.drawable.ic_plus,
                        "Load " + nextChunk + " more (" + remaining + " left)", false, new Runnable() {
                            @Override
                            public void run() {
                                visibleLimit += HISTORY_PAGE_SIZE;
                                appendNextBatch();
                            }
                        });
                footerWrap.addView(loadMoreBtn);
            } else if (filteredHistory.size() > HISTORY_PAGE_SIZE) {
                TextView endLbl = UiKit.label(act,
                        "Showing all " + filteredHistory.size() + " videos",
                        12f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
                endLbl.setPadding(0, UiKit.dp(act, 6), 0, UiKit.dp(act, 6));
                footerWrap.addView(endLbl);
            }
        }
    }

    @Override
    public void onResume() {
        if (skipFirstResume) {
            skipFirstResume = false;
            return;
        }
        reloadFromDb();
    }
}
