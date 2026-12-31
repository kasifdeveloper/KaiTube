package com.kaitube;

import android.app.Activity;
import android.os.Bundle;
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
 * Screen 22: Watch History with live search bar, single-item remove, and Clear all.
 */
public class HistoryActivity extends Activity {

    private LinearLayout listBox;
    private MiniPlayerHost miniPlayerHost;
    private final List<KaiTubeModels.VideoItem> allHistory = new ArrayList<>();
    private String searchQuery = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.styleWindow(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ThemeManager.bgColor(this));

        TextView clearAll = UiKit.pillButton(this, "Clear all", false);
        clearAll.setOnClickListener(new View.OnClickListener() {
    @Override
            public void onClick(View v) {
                KaiTubeDb.get(HistoryActivity.this).clearHistory();
                allHistory.clear();
                renderHistory();
                Toast.makeText(HistoryActivity.this, "Watch history cleared", Toast.LENGTH_SHORT).show();
            }
        });
        root.addView(UiKit.subScreenHeader(this, "Watch history", clearAll));

        // Live history search bar
        LinearLayout searchField = new LinearLayout(this);
        searchField.setOrientation(LinearLayout.HORIZONTAL);
        searchField.setGravity(Gravity.CENTER_VERTICAL);
        searchField.setBackground(UiKit.roundedRect(ThemeManager.surfaceColor(this), UiKit.dp(this, 12),
                1, ThemeManager.lineColor(this)));
        searchField.setPadding(UiKit.dp(this, 12), 0, UiKit.dp(this, 8), 0);
        LinearLayout.LayoutParams sflp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(this, 42));
        sflp.setMargins(UiKit.dp(this, 14), UiKit.dp(this, 4), UiKit.dp(this, 14), UiKit.dp(this, 10));
        searchField.setLayoutParams(sflp);
        searchField.addView(UiKit.iconView(this, R.drawable.ic_search, 17, ThemeManager.textMuted(this)));

        final EditText input = new EditText(this);
        input.setHint("Search watch history");
        input.setHintTextColor(ThemeManager.textMuted(this));
        input.setTextColor(ThemeManager.textPrimary(this));
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        input.setTypeface(UiKit.fontRegular(this));
        input.setSingleLine(true);
        input.setBackground(null);
        input.setPadding(UiKit.dp(this, 10), 0, UiKit.dp(this, 6), 0);
        input.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        input.addTextChangedListener(new TextWatcher() {
    @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

    @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim().toLowerCase(Locale.ENGLISH) : "";
                renderHistory();
            }

    @Override
            public void afterTextChanged(Editable s) {
            }
        });
        searchField.addView(input);
        root.addView(searchField);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setPadding(0, 0, 0, UiKit.dp(this, 96));
        sv.addView(listBox);
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        miniPlayerHost = MiniPlayerHost.attach(this);
        reloadFromDb();
            }

    private void reloadFromDb() {
                allHistory.clear();
        allHistory.addAll(KaiTubeDb.get(this).getHistory(200));
                renderHistory();
            }

    private void renderHistory() {
        listBox.removeAllViews();
        int shown = 0;
        for (final KaiTubeModels.VideoItem item : allHistory) {
            if (!searchQuery.isEmpty()) {
                String hay = ((item.title != null ? item.title : "") + " "
                        + (item.channelName != null ? item.channelName : "")).toLowerCase(Locale.ENGLISH);
                if (!hay.contains(searchQuery)) continue;
            }
            LinearLayout rowWrap = new LinearLayout(this);
            rowWrap.setOrientation(LinearLayout.HORIZONTAL);
            rowWrap.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout card = VideoCardBuilder.compactRow(this, item, 0, new VideoCardBuilder.VideoActions() {
    @Override
                public void onPlay(KaiTubeModels.VideoItem v) {
                    VideoCardBuilder.openPlayer(HistoryActivity.this, v);
            }

    @Override
                public void onMore(KaiTubeModels.VideoItem v) {
                    KaiTubeDb.get(HistoryActivity.this).deleteHistoryItem(v.id);
        reloadFromDb();
                    Toast.makeText(HistoryActivity.this, "Removed from history", Toast.LENGTH_SHORT).show();
            }

    @Override
                public void onChannel(KaiTubeModels.VideoItem v) {
                    VideoCardBuilder.openChannel(HistoryActivity.this, v.channelUrl, v.channelName);
            }
        });
            card.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            rowWrap.addView(card);

            ImageView delBtn = UiKit.iconButton(this, R.drawable.ic_close, 16, 36,
                    ThemeManager.textMuted(this), new Runnable() {
    @Override
                        public void run() {
                            KaiTubeDb.get(HistoryActivity.this).deleteHistoryItem(item.id);
        reloadFromDb();
            }
        });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(UiKit.dp(this, 36), UiKit.dp(this, 36));
            dlp.setMarginEnd(UiKit.dp(this, 6));
            rowWrap.addView(delBtn, dlp);

            listBox.addView(rowWrap);
            shown++;
            }

        if (shown == 0) {
            TextView empty = UiKit.label(this,
                    searchQuery.isEmpty() ? "No watch history yet." : "No matching history items.",
                    13.5f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(this, 24), UiKit.dp(this, 60), UiKit.dp(this, 24), 0);
            listBox.addView(empty);
            }
            }

    @Override
    protected void onResume() {
        super.onResume();
        ThemeManager.styleWindow(this);
        reloadFromDb();
        if (miniPlayerHost != null) miniPlayerHost.onResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (miniPlayerHost != null) miniPlayerHost.onPause();
    }

    @Override
    protected void onDestroy() {
        if (miniPlayerHost != null) miniPlayerHost.onDestroy();
        super.onDestroy();
    }

    @Override
    public void finish() {
        super.finish();
        AnimKit.transitionPop(this);
            }
            }
