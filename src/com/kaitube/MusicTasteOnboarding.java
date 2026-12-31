package com.kaitube;

import android.animation.LayoutTransition;
import android.app.Activity;
import android.app.Dialog;
import android.graphics.Outline;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Full-screen Flow-style 3-step onboarding for Music Mode:
 *  Step 1: Song Languages (Hindi, Bollywood, Punjabi, English, Urdu, Bhojpuri, South, etc.)
 *  Step 2: Language-tuned Artists (balanced across ALL selected languages + seamless additive
 *          in-grid Related Artists expansion directly below the tapped row + live search)
 *  Step 3: Moods & Vibes
 */
public final class MusicTasteOnboarding {

    private static final class ArtistOption {
        final String id;
        final String name;
        final String thumb;
        final String subtitle;

        ArtistOption(String id, String name, String thumb, String subtitle) {
            this.id = id == null ? "" : id;
            this.name = name == null ? "" : name;
            this.thumb = thumb == null ? "" : thumb;
            this.subtitle = subtitle == null ? "" : subtitle;
        }
        }

    private static final class ArtistCellHolder {
        final FrameLayout avatarWrap;
        final FrameLayout badge;
        final TextView nameTv;

        ArtistCellHolder(FrameLayout avatarWrap, FrameLayout badge, TextView nameTv) {
            this.avatarWrap = avatarWrap;
            this.badge = badge;
            this.nameTv = nameTv;
        }
        }

    public static final String[] SONG_LANGUAGES = {
            "Hindi", "Bollywood", "Punjabi", "English",
            "Urdu", "Bhojpuri", "Tamil", "Telugu",
            "Haryanvi", "Bengali", "Marathi", "Gujarati",
            "Kannada", "Malayalam", "K-Pop", "Instrumental"
    };

    private static final String[] PRESET_MOODS = {
            "Romantic", "Lo-Fi", "Chill", "Sad",
            "Party", "Workout", "90s Classics", "Hip-Hop",
            "Sufi", "Devotional", "Indie", "Pop",
            "Focus", "Drive"
    };

    private static final ExecutorService IO = Executors.newCachedThreadPool();
    private static boolean shownInCurrentProcess = false;

    private MusicTasteOnboarding() {}

    public static void maybeShowFirstTime(final Activity act, final Runnable onSaved) {
        if (act == null || act.isFinishing() || shownInCurrentProcess) return;
        if (MusicBrainEngine.get(act).isOnboardingDone()) return;
        shownInCurrentProcess = true;
        show(act, true, onSaved);
        }

/**
     * Quick Song Languages picker sheet for Music Settings.
 */
    public static void showLanguagesSheet(final Activity act, final Runnable onSaved) {
        if (act == null || act.isFinishing()) return;
        final MusicBrainEngine brain = MusicBrainEngine.get(act);
        final LinkedHashSet<String> selected = new LinkedHashSet<>(brain.getPreferredLanguages());

        UiKit.showBottomSheet(act, "Song Languages", null,
                new UiKit.SheetContentBuilder() {
                    @Override
                    public void build(LinearLayout body, final Dialog dialog) {
                        List<String> langs = new ArrayList<>();
                        for (String l : SONG_LANGUAGES) langs.add(l);
                        LinearLayout wrap = new LinearLayout(act);
                        wrap.setOrientation(LinearLayout.VERTICAL);
                        populatePillChips(act, wrap, langs, selected, null);
                        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                        wlp.bottomMargin = UiKit.dp(act, 14);
                        body.addView(wrap, wlp);

                        TextView saveBtn = UiKit.primaryButton(act, "Save Languages", new Runnable() {
                    @Override
                            public void run() {
                                brain.savePreferredLanguages(new ArrayList<>(selected));
                                MusicInnerTubeClient.get(act).clearCache();
                                dialog.dismiss();
                                if (onSaved != null) onSaved.run();
        }
                        });
                        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(act, 48));
                        blp.topMargin = UiKit.dp(act, 4);
                        blp.bottomMargin = UiKit.dp(act, 10);
                        body.addView(saveBtn, blp);
        }
                        });
        }

    private static String buildLanguageArtistQuery(String lang) {
        if (lang == null) return "Bollywood Hindi singers";
        String key = lang.trim().toLowerCase(Locale.US);
        if (key.equals("hindi")) return "Bollywood Hindi singers";
        if (key.equals("bollywood")) return "Bollywood playback singers";
        if (key.equals("punjabi")) return "Punjabi singers";
        if (key.equals("english")) return "English pop singers";
        if (key.equals("urdu")) return "Pakistani Urdu singers";
        if (key.equals("bhojpuri")) return "Bhojpuri singers";
        if (key.equals("tamil")) return "Tamil playback singers";
        if (key.equals("telugu")) return "Telugu playback singers";
        if (key.equals("haryanvi")) return "Haryanvi singers";
        if (key.equals("bengali")) return "Bengali singers";
        if (key.equals("marathi")) return "Marathi singers";
        if (key.equals("gujarati")) return "Gujarati singers";
        if (key.equals("kannada")) return "Kannada playback singers";
        if (key.equals("malayalam")) return "Malayalam playback singers";
        if (key.equals("k-pop")) return "K-Pop artists";
        if (key.equals("instrumental")) return "Instrumental music artists";
        return lang + " singers";
        }

    private static String buildLanguageSubtitle(Set<String> langs) {
        if (langs == null || langs.isEmpty()) {
            return "Tap artists to expand more like them";
        }
        List<String> list = new ArrayList<>(langs);
        if (list.size() == 1) {
            return list.get(0) + " artists • Tap any to expand similar";
        }
        if (list.size() == 2) {
            return list.get(0) + " & " + list.get(1) + " • Tap any to expand similar";
        }
        return list.get(0) + ", " + list.get(1) + " +" + (list.size() - 2) + " • Tap to expand similar";
        }

    public static void show(final Activity act, final boolean isFirstTime, final Runnable onSaved) {
        if (act == null || act.isFinishing()) return;

        final Handler ui = new Handler(Looper.getMainLooper());
        final MusicBrainEngine brain = MusicBrainEngine.get(act);

        final LinkedHashSet<String> selectedLanguages = new LinkedHashSet<>(brain.getPreferredLanguages());
        final LinkedHashMap<String, ArtistOption> selectedArtists = new LinkedHashMap<>();
        for (String a : brain.getPreferredArtists()) {
            selectedArtists.put(a.toLowerCase(Locale.US), new ArtistOption("", a, "", ""));
        }
        final LinkedHashSet<String> selectedMoods = new LinkedHashSet<>(brain.getPreferredMoods());

        final Dialog dialog = new Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(true);

        final int bg = ThemeManager.bgColor(act);
        final int textPri = ThemeManager.textPrimary(act);
        final int textMut = ThemeManager.textMuted(act);
        final int accent = ThemeManager.accent(act);

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);
        int topPad = UiKit.statusBarHeight(act) + UiKit.dp(act, 10);
        root.setPadding(UiKit.dp(act, 18), topPad, UiKit.dp(act, 18), UiKit.dp(act, 18));

        // 1. Top 3-Segment Progress Header
        LinearLayout topBar = new LinearLayout(act);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        final ImageView backBtn = UiKit.iconButton(act, R.drawable.ic_back, 20, 38, textPri, null);
        backBtn.setVisibility(View.INVISIBLE);
        topBar.addView(backBtn);

        LinearLayout segWrap = new LinearLayout(act);
        segWrap.setOrientation(LinearLayout.HORIZONTAL);
        segWrap.setGravity(Gravity.CENTER);
        final View[] segs = new View[3];
        for (int i = 0; i < 3; i++) {
            segs[i] = new View(act);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, UiKit.dp(act, 4), 1f);
            if (i < 2) slp.setMarginEnd(UiKit.dp(act, 6));
            segWrap.addView(segs[i], slp);
        }
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        swLp.setMargins(UiKit.dp(act, 14), 0, UiKit.dp(act, 14), 0);
        topBar.addView(segWrap, swLp);

        TextView skipBtn = UiKit.label(act, isFirstTime ? "Skip" : "Close", 13.5f, textMut, UiKit.fontSemiBold(act));
        skipBtn.setPadding(UiKit.dp(act, 8), UiKit.dp(act, 6), UiKit.dp(act, 4), UiKit.dp(act, 6));
        skipBtn.setOnClickListener(new View.OnClickListener() {
                    @Override
            public void onClick(View v) {
                if (isFirstTime) brain.markOnboardingDone(true);
                                dialog.dismiss();
        }
                        });
        topBar.addView(skipBtn);
        root.addView(topBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // 2. Step Title & Subtitle
        final TextView titleTv = UiKit.label(act, "Choose languages", 24f, textPri, UiKit.fontBold(act));
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tLp.topMargin = UiKit.dp(act, 14);
        root.addView(titleTv, tLp);

        final TextView subTv = UiKit.label(act, "Select the languages you listen to", 14f, textMut, UiKit.fontRegular(act));
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = UiKit.dp(act, 4);
        subLp.bottomMargin = UiKit.dp(act, 14);
        root.addView(subTv, subLp);

        // 3. Step Host (Step 0 = Languages, Step 1 = Artists, Step 2 = Moods)
        final FrameLayout stepHost = new FrameLayout(act);
        root.addView(stepHost, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // --- STEP 0: LANGUAGES VIEW ---
        final ScrollView step0View = new ScrollView(act);
        step0View.setVerticalScrollBarEnabled(false);
        final LinearLayout langWrap = new LinearLayout(act);
        langWrap.setOrientation(LinearLayout.VERTICAL);
        langWrap.setPadding(0, UiKit.dp(act, 6), 0, UiKit.dp(act, 24));
        step0View.addView(langWrap);

        // --- STEP 1: ARTISTS VIEW ---
        final LinearLayout step1View = new LinearLayout(act);
        step1View.setOrientation(LinearLayout.VERTICAL);
        step1View.setVisibility(View.GONE);

        // Search bar
        LinearLayout searchBox = new LinearLayout(act);
        searchBox.setOrientation(LinearLayout.HORIZONTAL);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setBackground(UiKit.roundedRect(
                ThemeManager.surfaceColor(act), UiKit.dp(act, 24), 1, ThemeManager.lineColor(act)));
        searchBox.setPadding(UiKit.dp(act, 14), 0, UiKit.dp(act, 8), 0);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(act, 46));
        sbLp.bottomMargin = UiKit.dp(act, 10);

        searchBox.addView(UiKit.iconView(act, R.drawable.ic_search, 18, textMut));
        final EditText searchInput = new EditText(act);
        searchInput.setHint("Search artists");
        searchInput.setHintTextColor(textMut);
        searchInput.setTextColor(textPri);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        searchInput.setSingleLine(true);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchInput.setBackground(null);
        LinearLayout.LayoutParams siLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        siLp.setMarginStart(UiKit.dp(act, 10));
        searchBox.addView(searchInput, siLp);

        final ImageView clearSearchBtn = UiKit.iconButton(act, R.drawable.ic_close, 16, 32, textMut, new Runnable() {
                    @Override
                            public void run() {
                searchInput.setText("");
        }
                        });
        clearSearchBtn.setVisibility(View.GONE);
        searchBox.addView(clearSearchBtn);
        step1View.addView(searchBox, sbLp);

        // Selected artists strip (compact pill chips at top)
        final HorizontalScrollView pickedStripScroll = new HorizontalScrollView(act);
        pickedStripScroll.setHorizontalScrollBarEnabled(false);
        pickedStripScroll.setVisibility(View.GONE);
        final LinearLayout pickedStripRow = new LinearLayout(act);
        pickedStripRow.setOrientation(LinearLayout.HORIZONTAL);
        pickedStripRow.setPadding(0, 0, 0, UiKit.dp(act, 10));
        pickedStripScroll.addView(pickedStripRow);
        step1View.addView(pickedStripScroll);

        // Seamless Artists Grid with smooth LayoutTransition for additive in-grid row expansion
        final ScrollView artistScroll = new ScrollView(act);
        artistScroll.setVerticalScrollBarEnabled(false);
        final LinearLayout artistListWrap = new LinearLayout(act);
        artistListWrap.setOrientation(LinearLayout.VERTICAL);
        artistListWrap.setPadding(0, UiKit.dp(act, 4), 0, UiKit.dp(act, 24));
        LayoutTransition listTransition = new LayoutTransition();
        listTransition.enableTransitionType(LayoutTransition.CHANGING);
        listTransition.setDuration(220);
        artistListWrap.setLayoutTransition(listTransition);
        artistScroll.addView(artistListWrap);
        step1View.addView(artistScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // --- STEP 2: MOODS VIEW ---
        final ScrollView step2View = new ScrollView(act);
        step2View.setVerticalScrollBarEnabled(false);
        step2View.setVisibility(View.GONE);
        final LinearLayout moodWrap = new LinearLayout(act);
        moodWrap.setOrientation(LinearLayout.VERTICAL);
        moodWrap.setPadding(0, UiKit.dp(act, 6), 0, UiKit.dp(act, 24));
        step2View.addView(moodWrap);

        stepHost.addView(step0View, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        stepHost.addView(step1View, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        stepHost.addView(step2View, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // 4. Bottom Action Bar
        LinearLayout bottomBar = new LinearLayout(act);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bbLp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bbLp.topMargin = UiKit.dp(act, 10);

        final TextView countTv = UiKit.label(act, "", 13f, textMut, UiKit.fontSemiBold(act));
        bottomBar.addView(countTv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final TextView primaryBtn = UiKit.primaryButton(act, "Next", null);
        primaryBtn.setMinWidth(UiKit.dp(act, 128));
        bottomBar.addView(primaryBtn);
        root.addView(bottomBar, bbLp);

        // State
        final int[] currentStep = {0}; // 0=Languages, 1=Artists, 2=Moods
        final List<ArtistOption> popularArtists = new ArrayList<>();
        final List<ArtistOption> searchResults = new ArrayList<>();
        final Set<String> expandedArtistKeys = new HashSet<>();
        final boolean[] inSearchMode = {false};
        final int[] searchSeq = {0};
        final int[] langLoadSeq = {0};
        final String[] lastLoadedLangSig = {""};
        final Runnable[] pendingSearch = {null};
        final Map<String, View> mainGridCells = new HashMap<>();

        final Runnable updateFooter = new Runnable() {
                    @Override
                            public void run() {
                if (currentStep[0] == 0) {
                    int n = selectedLanguages.size();
                    countTv.setText(n == 0 ? "Optional" : (n + " selected"));
                    primaryBtn.setText("Next");
                } else if (currentStep[0] == 1) {
                    int n = selectedArtists.size();
                    countTv.setText(n == 0 ? "Optional" : (n + " selected"));
                    primaryBtn.setText("Next");
                } else {
                    int total = selectedLanguages.size() + selectedArtists.size() + selectedMoods.size();
                    countTv.setText(selectedMoods.size() + " selected");
                    primaryBtn.setText(total > 0 ? "Done" : "Skip");
        }
        }
    };

        final Runnable[] renderPickedStripRef = new Runnable[1];
        final Runnable[] renderArtistsRef = new Runnable[1];

        final Runnable syncCellSelectionStates = new Runnable() {
                    @Override
                            public void run() {
                for (Map.Entry<String, View> e : mainGridCells.entrySet()) {
                    applyArtistCellSelected(act, e.getValue(), selectedArtists.containsKey(e.getKey()));
        }
        }
    };

        // Forward reference for ArtistToggle so newly expanded rows wire the exact same click handler
        final class ArtistToggle {
            void toggleFromGrid(ArtistOption ao) {
                String key = ao.name.toLowerCase(Locale.US);
                    boolean nowSelected;
                if (selectedArtists.containsKey(key)) {
                    selectedArtists.remove(key);
                        nowSelected = false;
                } else {
                    selectedArtists.put(key, ao);
                        nowSelected = true;
        }
                syncCellSelectionStates.run();
                renderPickedStripRef[0].run();
                updateFooter.run();

                if (nowSelected && !inSearchMode[0] && expandedArtistKeys.add(key)) {
                    expandRelatedDirectlyInGrid(ao);
        }
        }

            void toggleFromSearch(ArtistOption ao) {
                String key = ao.name.toLowerCase(Locale.US);
                if (selectedArtists.containsKey(key)) {
                    selectedArtists.remove(key);
                } else {
                    selectedArtists.put(key, ao);
        }
                renderPickedStripRef[0].run();
                renderArtistsRef[0].run();
                updateFooter.run();
        }

/**
             * Seamless additive in-grid expansion: fetches 3-6 unique related artists and inserts
             * them as normal 3-column grid rows directly below the tapped artist's row.
             * Never removes or replaces previously expanded artists!
 */
            void expandRelatedDirectlyInGrid(final ArtistOption picked) {
                if (picked == null || picked.name.isEmpty()) return;
                final int myLoadSeq = langLoadSeq[0];

                // Snapshot existing keys so we never insert duplicates
                final Set<String> existingKeys = new HashSet<>();
                for (ArtistOption cur : popularArtists) {
                    if (cur != null && cur.name != null) existingKeys.add(cur.name.toLowerCase(Locale.US));
        }
                existingKeys.add(picked.name.toLowerCase(Locale.US));

                IO.execute(new Runnable() {
                    @Override
                            public void run() {
                        final List<ArtistOption> found = new ArrayList<>();
                        final Set<String> seen = new LinkedHashSet<>(existingKeys);

                        // 1. Artist browse page ("Fans might also like")
                        if (picked.id != null && !picked.id.isEmpty()) {
                            try {
                                MusicModels.CollectionDetails det = MusicInnerTubeClient.get(act)
                                        .fetchCollectionDetails(picked.id, MusicModels.TYPE_ARTIST);
                                if (det != null) {
                                    for (MusicModels.HomeShelf sh : det.shelves) {
                                        for (MusicModels.CollectionItem ci : sh.items) {
                                            if (ci.type == MusicModels.TYPE_ARTIST
                                                    && ci.title != null && !ci.title.isEmpty()
                                                    && ci.thumb != null && !ci.thumb.isEmpty()
                                                    && seen.add(ci.title.toLowerCase(Locale.US))) {
                                                found.add(new ArtistOption(ci.id, ci.title, ci.thumb, ci.subtitle));
                                                if (found.size() >= 6) break;
        }
        }
                                        if (found.size() >= 6) break;
        }
        }
                            } catch (Throwable ignored) {}
        }

                        // 2. Fallback: YTM FILTER_ARTIST search
                        if (found.size() < 6) {
                            try {
                                MusicModels.SearchResults res = MusicInnerTubeClient.get(act)
                                        .search(picked.name + " singers", MusicInnerTubeClient.FILTER_ARTIST);
                                if (res != null) {
                                    for (MusicModels.CollectionItem ci : res.collections) {
                                        if (ci.title != null && !ci.title.isEmpty()
                                                    && ci.thumb != null && !ci.thumb.isEmpty()
                                                    && seen.add(ci.title.toLowerCase(Locale.US))) {
                                                found.add(new ArtistOption(ci.id, ci.title, ci.thumb, ci.subtitle));
                                            if (found.size() >= 6) break;
        }
        }
        }
                            } catch (Throwable ignored) {}
        }

                        if (found.isEmpty()) return;

                        // Keep clean full rows of 3 (either 6 or 3) so grid alignment stays spotless
                        final int insertCount = found.size() >= 6 ? 6 : (found.size() >= 3 ? 3 : found.size());
                        final List<ArtistOption> toInsert = new ArrayList<>(found.subList(0, insertCount));

                            ui.post(new Runnable() {
                    @Override
                            public void run() {
                                if (act.isFinishing() || !dialog.isShowing() || myLoadSeq != langLoadSeq[0]) return;
                if (inSearchMode[0]) {
                                    // Still add to popularArtists so when user clears search they appear
                                    for (ArtistOption na : toInsert) {
                                        if (!mainGridCells.containsKey(na.name.toLowerCase(Locale.US))) {
                                            popularArtists.add(na);
        }
        }
                    return;
        }

                                // Find tapped artist's current position in popularArtists (handles prior expansions!)
                                int pickedIdx = -1;
                                String pKey = picked.name.toLowerCase(Locale.US);
                                for (int i = 0; i < popularArtists.size(); i++) {
                                    if (popularArtists.get(i).name.toLowerCase(Locale.US).equals(pKey)) {
                                        pickedIdx = i;
                                        break;
        }
        }
                                if (pickedIdx < 0) return;

                                // Dedup again against any concurrent expansion that finished milliseconds earlier
                                List<ArtistOption> fresh = new ArrayList<>();
                                Set<String> liveKeys = new HashSet<>();
                                for (ArtistOption cur : popularArtists) {
                                    liveKeys.add(cur.name.toLowerCase(Locale.US));
        }
                                for (ArtistOption cand : toInsert) {
                                    if (liveKeys.add(cand.name.toLowerCase(Locale.US))) {
                                        fresh.add(cand);
        }
        }
                                if (fresh.isEmpty()) return;
                                if (fresh.size() > 3 && fresh.size() < 6) {
                                    fresh = new ArrayList<>(fresh.subList(0, 3));
        }

                                int rowIdx = pickedIdx / 3;
                                int listInsertPos = Math.min(popularArtists.size(), (rowIdx + 1) * 3);
                                int viewInsertPos = Math.min(artistListWrap.getChildCount(), rowIdx + 1);

                                popularArtists.addAll(listInsertPos, fresh);

                    int avSize = UiKit.dp(act, 84);
                                int insertedRows = 0;
                                for (int i = 0; i < fresh.size(); i += 3) {
                                    LinearLayout newRow = new LinearLayout(act);
                                    newRow.setOrientation(LinearLayout.HORIZONTAL);
                        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                            rlp.bottomMargin = UiKit.dp(act, 14);

                                    int end = Math.min(fresh.size(), i + 3);
                                    for (int j = i; j < end; j++) {
                                        final ArtistOption na = fresh.get(j);
                                        String nk = na.name.toLowerCase(Locale.US);
                                        boolean sel = selectedArtists.containsKey(nk);
                                        View cell = buildArtistGridCell(act, na, sel, avSize, new Runnable() {
                    @Override
                            public void run() {
                                                toggleFromGrid(na);
        }
                        });
                                        mainGridCells.put(nk, cell);
                                        newRow.addView(cell, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
                                    int rem = (end - i) % 3;
                                    if (rem != 0) {
                        for (int k = rem; k < 3; k++) {
                                            newRow.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1f));
        }
        }

                                    newRow.setAlpha(0f);
                                    newRow.setTranslationY(UiKit.dp(act, 10));
                                    artistListWrap.addView(newRow, viewInsertPos + insertedRows, rlp);
                                    newRow.animate().alpha(1f).translationY(0f).setDuration(200).start();
                                    insertedRows++;
        }
        }
                        });
        }
                        });
        }
        }
        final ArtistToggle artistToggle = new ArtistToggle();

        renderPickedStripRef[0] = new Runnable() {
                    @Override
                            public void run() {
                pickedStripRow.removeAllViews();
                if (selectedArtists.isEmpty()) {
        pickedStripScroll.setVisibility(View.GONE);
                    return;
        }
                pickedStripScroll.setVisibility(View.VISIBLE);
                int ink = MusicHubController.contrastInkFor(accent);
                for (final Map.Entry<String, ArtistOption> entry : selectedArtists.entrySet()) {
                    final String key = entry.getKey();
                    final ArtistOption ao = entry.getValue();
                    TextView chip = UiKit.label(act, ao.name + "  ×", 12f, ink, UiKit.fontSemiBold(act));
                    chip.setPadding(UiKit.dp(act, 11), UiKit.dp(act, 6), UiKit.dp(act, 11), UiKit.dp(act, 6));
                    chip.setBackground(UiKit.roundedRect(accent, UiKit.dp(act, 16), 0, 0));
                    chip.setOnClickListener(new View.OnClickListener() {
                    @Override
            public void onClick(View v) {
                    selectedArtists.remove(key);
                renderPickedStripRef[0].run();
                if (inSearchMode[0]) {
                renderArtistsRef[0].run();
                } else {
                syncCellSelectionStates.run();
        }
                updateFooter.run();
        }
                        });
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    clp.setMarginEnd(UiKit.dp(act, 7));
                    pickedStripRow.addView(chip, clp);
        }
        }
    };

        renderArtistsRef[0] = new Runnable() {
                    @Override
                            public void run() {
                LayoutTransition savedLt = artistListWrap.getLayoutTransition();
                artistListWrap.setLayoutTransition(null);
                artistListWrap.removeAllViews();
                mainGridCells.clear();

                List<ArtistOption> list = inSearchMode[0] ? searchResults : popularArtists;
                if (list.isEmpty()) {
                if (inSearchMode[0]) {
                        TextView emptyTv = UiKit.label(act, "Searching artists…", 13.5f, textMut, UiKit.fontMedium(act));
                        emptyTv.setPadding(UiKit.dp(act, 4), UiKit.dp(act, 12), 0, 0);
                        artistListWrap.addView(emptyTv);
                } else {
                        for (int r = 0; r < 4; r++) {
                        LinearLayout row = new LinearLayout(act);
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                        rlp.bottomMargin = UiKit.dp(act, 16);
                        for (int c = 0; c < 3; c++) {
                            LinearLayout col = new LinearLayout(act);
                            col.setOrientation(LinearLayout.VERTICAL);
                            col.setGravity(Gravity.CENTER_HORIZONTAL);
                            View circle = new View(act);
                            circle.setBackground(UiKit.circle(ThemeManager.surface2Color(act)));
                            col.addView(circle, new LinearLayout.LayoutParams(UiKit.dp(act, 82), UiKit.dp(act, 82)));
                            View bar = new View(act);
                            bar.setBackground(UiKit.roundedRect(ThemeManager.surface2Color(act), UiKit.dp(act, 5), 0, 0));
                            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(UiKit.dp(act, 62), UiKit.dp(act, 10));
                            blp.topMargin = UiKit.dp(act, 8);
                            col.addView(bar, blp);
                            row.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
                        artistListWrap.addView(row, rlp);
        }
        }
                    artistListWrap.setLayoutTransition(savedLt);
                    return;
        }

                if (inSearchMode[0]) {
                    for (final ArtistOption ao : list) {
                    boolean sel = selectedArtists.containsKey(ao.name.toLowerCase(Locale.US));
                        artistListWrap.addView(buildArtistRow(act, ao, sel, new Runnable() {
                    @Override
                            public void run() {
                                artistToggle.toggleFromSearch(ao);
        }
                        }));
        }
                } else {
                    LinearLayout row = null;
                    int avSize = UiKit.dp(act, 84);
                    for (int i = 0; i < list.size(); i++) {
                        if (i % 3 == 0) {
                            row = new LinearLayout(act);
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                            rlp.bottomMargin = UiKit.dp(act, 14);
                        artistListWrap.addView(row, rlp);
        }
                        final ArtistOption ao = list.get(i);
                String key = ao.name.toLowerCase(Locale.US);
                    boolean sel = selectedArtists.containsKey(key);
                        View cell = buildArtistGridCell(act, ao, sel, avSize, new Runnable() {
                    @Override
                            public void run() {
                                artistToggle.toggleFromGrid(ao);
        }
                        });
                        mainGridCells.put(key, cell);
                        row.addView(cell, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
                    int rem = list.size() % 3;
                    if (rem != 0 && row != null) {
                        for (int k = rem; k < 3; k++) {
                            row.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1f));
        }
        }
        }

                    artistListWrap.setLayoutTransition(savedLt);
        }
    };

        // Load real artists strictly tuned and round-robin balanced across ALL chosen languages
        final Runnable loadLanguageTunedArtists = new Runnable() {
                    @Override
                            public void run() {
                final String langSig = selectedLanguages.toString();
                if (langSig.equals(lastLoadedLangSig[0]) && !popularArtists.isEmpty()) return;
                lastLoadedLangSig[0] = langSig;
                final int myLoadSeq = ++langLoadSeq[0];

                expandedArtistKeys.clear();
                popularArtists.clear();
                renderArtistsRef[0].run();

                final List<String> chosenLangs = new ArrayList<>(selectedLanguages);
                IO.execute(new Runnable() {
                    @Override
                            public void run() {
                        final List<String> queries = new ArrayList<>();
                        if (chosenLangs.isEmpty()) {
                            queries.add("Bollywood Hindi singers");
                            queries.add("Punjabi singers");
                            queries.add("English pop singers");
                } else {
                            int maxLangs = Math.min(6, chosenLangs.size());
                            for (int i = 0; i < maxLangs; i++) {
                                queries.add(buildLanguageArtistQuery(chosenLangs.get(i)));
        }
        }

                        final List<List<ArtistOption>> buckets = new ArrayList<>();
                        final Set<String> seen = new LinkedHashSet<>();

                        for (String q : queries) {
                            List<ArtistOption> bucket = new ArrayList<>();
                            try {
                                MusicModels.SearchResults res = MusicInnerTubeClient.get(act)
                                        .search(q, MusicInnerTubeClient.FILTER_ARTIST);
                                if (res != null) {
                                    if (res.topResult != null
                                            && res.topResult.title != null && !res.topResult.title.isEmpty()
                                            && res.topResult.thumb != null && !res.topResult.thumb.isEmpty()
                                            && seen.add(res.topResult.title.toLowerCase(Locale.US))) {
                                        bucket.add(new ArtistOption(res.topResult.id, res.topResult.title,
                                                res.topResult.thumb, res.topResult.subtitle));
        }
                                    for (MusicModels.CollectionItem ci : res.collections) {
                                        if (ci.title != null && !ci.title.isEmpty()
                                                    && ci.thumb != null && !ci.thumb.isEmpty()
                                                    && seen.add(ci.title.toLowerCase(Locale.US))) {
                                            bucket.add(new ArtistOption(ci.id, ci.title, ci.thumb, ci.subtitle));
                                            if (bucket.size() >= 15) break;
        }
        }
        }
                            } catch (Throwable ignored) {}
                            if (!bucket.isEmpty()) buckets.add(bucket);
        }

                        final List<ArtistOption> live = new ArrayList<>();
                        int maxTotal = 30;
                        int idx = 0;
                        boolean addedAny = true;
                        while (live.size() < maxTotal && addedAny) {
                            addedAny = false;
                            for (List<ArtistOption> b : buckets) {
                                if (idx < b.size()) {
                                    live.add(b.get(idx));
                                    addedAny = true;
                                    if (live.size() >= maxTotal) break;
        }
        }
                            idx++;
        }

                        if ((chosenLangs.isEmpty() && live.size() < 24) || live.size() < 6) {
                            try {
                                MusicModels.HomeFeed charts = MusicInnerTubeClient.get(act).fetchCharts(false);
                                if (charts != null) {
                                    for (MusicModels.HomeShelf sh : charts.shelves) {
                                        for (MusicModels.CollectionItem ci : sh.items) {
                                            if (ci.type == MusicModels.TYPE_ARTIST
                                                    && ci.title != null && !ci.title.isEmpty()
                                                    && ci.thumb != null && !ci.thumb.isEmpty()
                                                    && seen.add(ci.title.toLowerCase(Locale.US))) {
                                            live.add(new ArtistOption(ci.id, ci.title, ci.thumb, ci.subtitle));
                                    if (live.size() >= maxTotal) break;
        }
        }
                                    if (live.size() >= maxTotal) break;
        }
        }
                            } catch (Throwable ignored) {}
        }

                        // Keep initial grid a clean multiple of 3
                        if (live.size() > 3 && live.size() % 3 != 0) {
                            int trim = live.size() - (live.size() % 3);
                            while (live.size() > trim) live.remove(live.size() - 1);
        }

                            ui.post(new Runnable() {
                    @Override
                            public void run() {
                                if (act.isFinishing() || !dialog.isShowing() || myLoadSeq != langLoadSeq[0]) return;
                popularArtists.clear();
                                popularArtists.addAll(live);
                                if (!inSearchMode[0]) renderArtistsRef[0].run();
        }
                        });
        }
                        });
        }
    };

        List<String> langList = new ArrayList<>();
        for (String l : SONG_LANGUAGES) langList.add(l);
        populatePillChips(act, langWrap, langList, selectedLanguages, updateFooter);

        List<String> moodList = new ArrayList<>();
        for (String m : PRESET_MOODS) moodList.add(m);
        populatePillChips(act, moodWrap, moodList, selectedMoods, updateFooter);

        final Runnable applyStep = new Runnable() {
                    @Override
                            public void run() {
                step0View.setVisibility(currentStep[0] == 0 ? View.VISIBLE : View.GONE);
                step1View.setVisibility(currentStep[0] == 1 ? View.VISIBLE : View.GONE);
                step2View.setVisibility(currentStep[0] == 2 ? View.VISIBLE : View.GONE);
                backBtn.setVisibility(currentStep[0] > 0 ? View.VISIBLE : View.INVISIBLE);

        for (int i = 0; i < 3; i++) {
                    segs[i].setBackground(UiKit.roundedRect(
                            i <= currentStep[0] ? accent : ThemeManager.lineColor(act),
                            UiKit.dp(act, 2), 0, 0));
        }

                if (currentStep[0] == 0) {
                    titleTv.setText("Song languages");
                    subTv.setText("Select languages you listen to");
                } else if (currentStep[0] == 1) {
                    titleTv.setText("Pick your artists");
                    subTv.setText(buildLanguageSubtitle(selectedLanguages));
                    loadLanguageTunedArtists.run();
                } else {
                    titleTv.setText("Pick your vibes");
                    subTv.setText("Choose moods you enjoy");
        }
                updateFooter.run();
        }
    };

        backBtn.setOnClickListener(new View.OnClickListener() {
                    @Override
            public void onClick(View v) {
                if (currentStep[0] > 0) {
                    currentStep[0]--;
                    applyStep.run();
        }
        }
                        });

        primaryBtn.setOnClickListener(new View.OnClickListener() {
                    @Override
            public void onClick(View v) {
                if (currentStep[0] < 2) {
                    currentStep[0]++;
                    applyStep.run();
                } else {
                    List<String> names = new ArrayList<>();
                    for (ArtistOption ao : selectedArtists.values()) names.add(ao.name);
                    if (names.isEmpty() && selectedMoods.isEmpty() && selectedLanguages.isEmpty()) {
                        brain.markOnboardingDone(true);
                                dialog.dismiss();
                    return;
        }
                    brain.saveOnboardingTaste(names, new ArrayList<>(selectedMoods), new ArrayList<>(selectedLanguages));
                                MusicInnerTubeClient.get(act).clearCache();
                                dialog.dismiss();
                                if (onSaved != null) onSaved.run();
        }
        }
                        });

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                    @Override
            public void afterTextChanged(Editable s) {
                if (pendingSearch[0] != null) ui.removeCallbacks(pendingSearch[0]);
                final String q = s == null ? "" : s.toString().trim();
                clearSearchBtn.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                if (q.isEmpty()) {
                    inSearchMode[0] = false;
                    searchSeq[0]++;
                renderArtistsRef[0].run();
                    return;
        }
                inSearchMode[0] = true;
                final int mySeq = ++searchSeq[0];
                pendingSearch[0] = new Runnable() {
                    @Override
                            public void run() {
                IO.execute(new Runnable() {
                    @Override
                            public void run() {
                        final List<ArtistOption> found = new ArrayList<>();
                            try {
                                MusicModels.SearchResults res = MusicInnerTubeClient.get(act)
                                        .search(q, MusicInnerTubeClient.FILTER_ARTIST);
                                if (res != null) {
                                        Set<String> seen = new LinkedHashSet<>();
                                        if (res.topResult != null && !res.topResult.title.isEmpty()
                                            && seen.add(res.topResult.title.toLowerCase(Locale.US))) {
                                            found.add(new ArtistOption(res.topResult.id, res.topResult.title,
                                                res.topResult.thumb, res.topResult.subtitle));
        }
                                    for (MusicModels.CollectionItem ci : res.collections) {
                                        if (ci.title != null && !ci.title.isEmpty()
                                                    && seen.add(ci.title.toLowerCase(Locale.US))) {
                                                found.add(new ArtistOption(ci.id, ci.title, ci.thumb, ci.subtitle));
        }
        }
        }
                            } catch (Throwable ignored) {}
                            ui.post(new Runnable() {
                    @Override
                            public void run() {
                                        if (act.isFinishing() || mySeq != searchSeq[0]) return;
                                        searchResults.clear();
                                        searchResults.addAll(found);
                renderArtistsRef[0].run();
        }
                        });
        }
                        });
        }
    };
                ui.postDelayed(pendingSearch[0], 300);
        }
                        });

        searchInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                    @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                return actionId == EditorInfo.IME_ACTION_SEARCH;
        }
                        });

                renderPickedStripRef[0].run();
                    applyStep.run();

        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
        }
        dialog.show();
        }

    private static void applyArtistCellSelected(Activity act, View cell, boolean selected) {
        if (cell == null) return;
        Object tag = cell.getTag();
        if (!(tag instanceof ArtistCellHolder)) return;
        ArtistCellHolder h = (ArtistCellHolder) tag;
            int accent = ThemeManager.accent(act);
        if (selected) {
            h.avatarWrap.setBackground(UiKit.circle(accent));
            int p = UiKit.dp(act, 3);
            h.avatarWrap.setPadding(p, p, p, p);
            h.badge.setVisibility(View.VISIBLE);
            h.nameTv.setTextColor(accent);
            h.nameTv.setTypeface(UiKit.fontBold(act));
                } else {
            h.avatarWrap.setBackground(null);
            h.avatarWrap.setPadding(0, 0, 0, 0);
            h.badge.setVisibility(View.GONE);
            h.nameTv.setTextColor(ThemeManager.textPrimary(act));
            h.nameTv.setTypeface(UiKit.fontMedium(act));
        }
        }

    private static View buildArtistGridCell(final Activity act, ArtistOption ao, boolean selected,
                                            int size, final Runnable onClick) {
        LinearLayout cell = new LinearLayout(act);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(UiKit.dp(act, 4), UiKit.dp(act, 2), UiKit.dp(act, 4), UiKit.dp(act, 2));

        FrameLayout avatarWrap = new FrameLayout(act);
        avatarWrap.setLayoutParams(new LinearLayout.LayoutParams(size, size));

        ImageView iv = new ImageView(act);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundColor(ThemeManager.surface2Color(act));
        iv.setClipToOutline(true);
        iv.setOutlineProvider(new ViewOutlineProvider() {
                    @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
        }
                        });
        if (ao.thumb != null && !ao.thumb.isEmpty()) {
            ImageLoader.load(iv, ao.thumb);
        }
        avatarWrap.addView(iv, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

            int accent = ThemeManager.accent(act);
            FrameLayout badge = new FrameLayout(act);
            badge.setBackground(UiKit.circle(accent));
            ImageView chk = UiKit.iconView(act, R.drawable.ic_check, 12, MusicHubController.contrastInkFor(accent));
            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(UiKit.dp(act, 12), UiKit.dp(act, 12));
            clp.gravity = Gravity.CENTER;
            badge.addView(chk, clp);
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(UiKit.dp(act, 21), UiKit.dp(act, 21));
            blp.gravity = Gravity.BOTTOM | Gravity.END;
            avatarWrap.addView(badge, blp);

        cell.addView(avatarWrap);

        TextView nameTv = UiKit.label(act, ao.name, 12f,
                ThemeManager.textPrimary(act), UiKit.fontMedium(act));
        nameTv.setGravity(Gravity.CENTER);
        nameTv.setMaxLines(2);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = UiKit.dp(act, 6);
        cell.addView(nameTv, nlp);

        cell.setTag(new ArtistCellHolder(avatarWrap, badge, nameTv));
        applyArtistCellSelected(act, cell, selected);

        cell.setOnClickListener(new View.OnClickListener() {
                    @Override
            public void onClick(View v) {
                if (onClick != null) onClick.run();
        }
                        });
        AnimKit.applyPressScale(cell);
        return cell;
        }

    private static View buildArtistRow(final Activity act, ArtistOption ao, boolean selected,
                                       final Runnable onClick) {
                        LinearLayout row = new LinearLayout(act);
                        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiKit.dp(act, 10), UiKit.dp(act, 8), UiKit.dp(act, 10), UiKit.dp(act, 8));
        row.setBackground(UiKit.roundedRect(
                selected ? ThemeManager.surface2Color(act) : ThemeManager.surfaceColor(act),
                UiKit.dp(act, 14), 1,
                selected ? ThemeManager.accent(act) : ThemeManager.lineColor(act)));

        int avSz = UiKit.dp(act, 46);
        ImageView iv = new ImageView(act);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundColor(ThemeManager.surface2Color(act));
        iv.setClipToOutline(true);
        iv.setOutlineProvider(new ViewOutlineProvider() {
                    @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
        }
                        });
        if (ao.thumb != null && !ao.thumb.isEmpty()) {
            ImageLoader.load(iv, ao.thumb);
        }
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(avSz, avSz);
        avLp.setMarginEnd(UiKit.dp(act, 12));
        row.addView(iv, avLp);

        LinearLayout info = new LinearLayout(act);
        info.setOrientation(LinearLayout.VERTICAL);
        TextView title = UiKit.label(act, ao.name, 14.5f, ThemeManager.textPrimary(act), UiKit.fontSemiBold(act));
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(title);
        if (ao.subtitle != null && !ao.subtitle.isEmpty()) {
            TextView sub = UiKit.label(act, ao.subtitle, 12f, ThemeManager.textMuted(act), UiKit.fontRegular(act));
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(sub);
        }
        row.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            int accent = ThemeManager.accent(act);
        FrameLayout chkCircle = new FrameLayout(act);
        chkCircle.setBackground(UiKit.circle(selected ? accent : ThemeManager.surface2Color(act)));
        if (selected) {
            ImageView ic = UiKit.iconView(act, R.drawable.ic_check, 14, MusicHubController.contrastInkFor(accent));
            FrameLayout.LayoutParams icLp = new FrameLayout.LayoutParams(UiKit.dp(act, 14), UiKit.dp(act, 14));
            icLp.gravity = Gravity.CENTER;
            chkCircle.addView(ic, icLp);
                } else {
            TextView plus = UiKit.label(act, "+", 16f, ThemeManager.textMuted(act), UiKit.fontBold(act));
            plus.setGravity(Gravity.CENTER);
            chkCircle.addView(plus, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }
        row.addView(chkCircle, new LinearLayout.LayoutParams(UiKit.dp(act, 28), UiKit.dp(act, 28)));

        row.setOnClickListener(new View.OnClickListener() {
                    @Override
            public void onClick(View v) {
                if (onClick != null) onClick.run();
        }
                        });
        AnimKit.applyPressScale(row);

                        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = UiKit.dp(act, 8);
        row.setLayoutParams(rlp);
        return row;
        }

    private static void populatePillChips(final Activity act, LinearLayout container,
                                          List<String> items, final Set<String> selectedSet,
                                          final Runnable onChanged) {
        int maxRowChars = 30;
        LinearLayout currentRow = null;
        int rowChars = 0;

        for (final String item : items) {
            int estChars = item.length() + 5;
            if (currentRow == null || (rowChars > 0 && rowChars + estChars > maxRowChars)) {
                currentRow = new LinearLayout(act);
                currentRow.setOrientation(LinearLayout.HORIZONTAL);
                        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = UiKit.dp(act, 10);
                container.addView(currentRow, rlp);
                rowChars = 0;
        }

            final TextView chip = new TextView(act);
            chip.setSingleLine(true);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setTextSize(13.5f);
            chip.setTypeface(UiKit.fontSemiBold(act));
            chip.setPadding(UiKit.dp(act, 16), UiKit.dp(act, 10), UiKit.dp(act, 16), UiKit.dp(act, 10));

            stylePillChip(act, chip, item, selectedSet.contains(item));
                    chip.setOnClickListener(new View.OnClickListener() {
                    @Override
            public void onClick(View v) {
                    boolean nowSelected;
                    if (selectedSet.contains(item)) {
                        selectedSet.remove(item);
                        nowSelected = false;
                } else {
                        selectedSet.add(item);
                        nowSelected = true;
        }
                    stylePillChip(act, chip, item, nowSelected);
                    if (onChanged != null) onChanged.run();
        }
                        });
            AnimKit.applyPressScale(chip);

                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.setMarginEnd(UiKit.dp(act, 9));
            currentRow.addView(chip, clp);
            rowChars += estChars;
        }
        }

    private static void stylePillChip(Activity act, TextView chip, String label, boolean selected) {
        chip.setText(selected ? ("✓  " + label) : label);
            int accent = ThemeManager.accent(act);
        if (selected) {
            chip.setTextColor(MusicHubController.contrastInkFor(accent));
            chip.setBackground(UiKit.roundedRect(accent, UiKit.dp(act, 20), 0, 0));
                } else {
            chip.setTextColor(ThemeManager.textPrimary(act));
            chip.setBackground(UiKit.roundedRect(
                    ThemeManager.surface2Color(act), UiKit.dp(act, 20),
                    UiKit.dp(act, 1), ThemeManager.lineColor(act)));
        }
        }
        }
