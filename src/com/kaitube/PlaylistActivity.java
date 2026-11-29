package com.kaitube;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Screen 21: Local + Remote YouTube Playlist screen (Play all, Shuffle, video list).
 */
public class PlaylistActivity extends Activity {

    public static final String EXTRA_ID = "pl_id";
    public static final String EXTRA_PLAYLIST_ID = "pl_id";
    public static final String EXTRA_NAME = "pl_name";
    public static final String EXTRA_PLAYLIST_NAME = "pl_name";
    public static final String EXTRA_REMOTE_URL = "pl_remote_url";

    private final List<KaiTubeModels.VideoItem> items = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeManager.styleWindow(this);

        long id = getIntent().getLongExtra(EXTRA_ID, 1L);
        String name = getIntent().getStringExtra(EXTRA_NAME);
        if (name == null) name = "Playlist";
        String remoteUrl = getIntent().getStringExtra(EXTRA_REMOTE_URL);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ThemeManager.bgColor(this));
        root.setPadding(0, UiKit.statusBarHeight(this) + UiKit.dp(this, 8), 0, 0);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 8), UiKit.dp(this, 14), UiKit.dp(this, 10));
        ImageView back = UiKit.iconButton(this, R.drawable.ic_back, 21, 40, ThemeManager.textPrimary(this), new Runnable() {
            @Override
            public void run() {
                finish();
            }
        });
        top.addView(back);
        top.addView(UiKit.label(this, name, 19f, ThemeManager.textPrimary(this), UiKit.fontSemiBold(this)));
        root.addView(top);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 4), UiKit.dp(this, 14), UiKit.dp(this, 12));

        TextView playAll = UiKit.pillButton(this, "Play all", true);
        playAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (items.isEmpty()) {
                    Toast.makeText(PlaylistActivity.this, "Playlist is empty", Toast.LENGTH_SHORT).show();
                    return;
                }
                PlayerEngine engine = PlayerEngine.get(PlaylistActivity.this);
                engine.clearQueue();
                for (int i = 1; i < items.size(); i++) {
                    engine.enqueue(items.get(i));
                }
                VideoCardBuilder.openPlayer(PlaylistActivity.this, items.get(0));
            }
        });
        btns.addView(playAll);

        TextView shuf = UiKit.pillButton(this, "Shuffle", false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.setMarginStart(UiKit.dp(this, 8));
        shuf.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (items.isEmpty()) return;
                Collections.shuffle(items);
                PlayerEngine engine = PlayerEngine.get(PlaylistActivity.this);
                engine.clearQueue();
                for (int i = 1; i < items.size(); i++) {
                    engine.enqueue(items.get(i));
                }
                VideoCardBuilder.openPlayer(PlaylistActivity.this, items.get(0));
            }
        });
        btns.addView(shuf, slp);
        root.addView(btns);

        ScrollView sv = new ScrollView(this);
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, 0, UiKit.statusBarHeight(this) + UiKit.dp(this, 8));
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        if (remoteUrl != null && !remoteUrl.isEmpty()) {
            ProgressBar pb = new ProgressBar(this);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(UiKit.dp(this, 28), UiKit.dp(this, 28));
            plp.gravity = Gravity.CENTER_HORIZONTAL;
            plp.topMargin = UiKit.dp(this, 36);
            list.addView(pb, plp);

            YouTubeRepository.fetchRemotePlaylist(remoteUrl, new YouTubeRepository.Callback<List<KaiTubeModels.VideoItem>>() {
                @Override
                public void onSuccess(List<KaiTubeModels.VideoItem> result) {
                    items.clear();
                    items.addAll(result);
                    renderItems(list);
                }

                @Override
                public void onError(String message) {
                    list.removeAllViews();
                    list.addView(UiKit.label(PlaylistActivity.this, message, 13.5f,
                            ThemeManager.textMuted(PlaylistActivity.this), UiKit.fontRegular(PlaylistActivity.this)));
                }
            });
        } else {
            items.addAll(KaiTubeDb.get(this).getPlaylistItems(id));
            renderItems(list);
        }
    }

    private void renderItems(LinearLayout list) {
        list.removeAllViews();
        if (items.isEmpty()) {
            TextView empty = UiKit.label(this, "No videos saved in this playlist yet.",
                    13.5f, ThemeManager.textMuted(this), UiKit.fontRegular(this));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(this, 24), UiKit.dp(this, 48), UiKit.dp(this, 24), 0);
            list.addView(empty);
            return;
        }
        VideoCardBuilder.VideoActions actions = new VideoCardBuilder.VideoActions() {
            @Override
            public void onPlay(KaiTubeModels.VideoItem v) {
                VideoCardBuilder.openPlayer(PlaylistActivity.this, v);
            }

            @Override
            public void onMore(KaiTubeModels.VideoItem v) {
                PlayerEngine.get(PlaylistActivity.this).enqueue(v);
                Toast.makeText(PlaylistActivity.this, "Added to Up Next", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onChannel(KaiTubeModels.VideoItem v) {
                VideoCardBuilder.openChannel(PlaylistActivity.this, v.channelUrl, v.channelName);
            }
        };
        for (int i = 0; i < items.size(); i++) {
            list.addView(VideoCardBuilder.compactRow(this, items.get(i), i + 1, actions));
        }
    }

    @Override
    public void finish() {
        super.finish();
        AnimKit.transitionPop(this);
    }
}
