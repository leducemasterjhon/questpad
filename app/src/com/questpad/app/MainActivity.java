package com.questpad.app;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The sound board. */
public final class MainActivity extends Activity implements AudioEngine.Callback, PadView.Listener {
    static final String VERSION = "2.2";
    /** Engine id of the editor preview, so it is not shown as "now playing". */
    static final String PREVIEW_ID = "__preview__";

    static final String PREF_MIC = "mic";
    static final String PREF_OVERLAP = "overlap";
    static final String PREF_TAP_STOPS = "tapStops";
    static final String PREF_MASTER = "master";
    static final String PREF_BOOST = "boost";
    static final String PREF_MAX_VOLUME = "maxVolume";
    static final String PREF_GATE_MIC = "gateMic";
    private static final String PREF_FAV_ONLY = "favOnly";
    private static final String PREF_MIGRATED = "migrated_v1";

    private static final int REQ_PICK = 1;
    private static final int REQ_MIC = 2;
    private static final int COMPACT_DP = 760;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    final Handler main = new Handler(Looper.getMainLooper());
    SharedPreferences prefs;
    SoundStore store;
    AudioEngine engine;
    private ExecutorService io;

    // ---- views ----
    private LogoView logo;
    private TextView subtitle;
    private EditText search;
    private TextView clearSearch, chipAll, chipFav;
    private ScrollView scroll;
    private PadGrid grid;
    private AddTile addTile;
    private LinearLayout emptyBox;
    private TextView emptyIcon, emptyTitle, emptyText, emptyPrimary, emptySecondary;
    private TextView segMic, segNormal;
    private TextView nowPlaying, stopBtn;
    private TextView snack;

    // ---- state ----
    private final Map<String, PadView> pads = new HashMap<>();
    private final List<Sound> visible = new ArrayList<>();
    private final List<Sheet> openSheets = new ArrayList<>();
    private boolean compact;
    private String query = "";
    private boolean favOnly;
    private boolean tapStops;
    private int masterPct;
    private EditSheet editSheet;
    private RecordSheet recordSheet;
    private long lastPickAt;

    // ---- import batch ----
    private int batchTotal, batchDone, batchOk;
    private String batchError;
    private Sound batchLast;

    // =========================================================================================
    // lifecycle
    // =========================================================================================

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Ui.init(this);
        prefs = getSharedPreferences("questpad", MODE_PRIVATE);
        store = new SoundStore(this, prefs);
        store.deleteOrphans(); // before any import starts
        store.refreshMissing();

        engine = new AudioEngine(this, this);
        boolean mic = prefs.contains(PREF_MIC) ? prefs.getBoolean(PREF_MIC, true)
                : getSharedPreferences("pad", MODE_PRIVATE).getBoolean("mic", true); // v1 setting
        engine.setMicMode(mic);
        engine.setOverlap(prefs.getBoolean(PREF_OVERLAP, true));
        masterPct = clampPct(prefs.getInt(PREF_MASTER, 100));
        engine.setMasterVolume(masterPct / 100f);
        engine.setBoostDb(prefs.getInt(PREF_BOOST, 0));
        engine.setMaxCallVolume(prefs.getBoolean(PREF_MAX_VOLUME, false));
        engine.setGateMic(prefs.getBoolean(PREF_GATE_MIC, false));
        tapStops = prefs.getBoolean(PREF_TAP_STOPS, true);
        favOnly = prefs.getBoolean(PREF_FAV_ONLY, false);
        setVolumeControlStream(mic ? AudioManager.STREAM_VOICE_CALL : AudioManager.STREAM_MUSIC);

        io = Executors.newSingleThreadExecutor();
        compact = isCompact(getResources().getConfiguration());
        buildUi();

        migrateV1();
        probeUnknownDurations();
        if (saved == null) handleIntent(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent);
    }

    @Override protected void onResume() {
        super.onResume();
        // files can only vanish from outside (for example "clear data" of a backup tool)
        boolean changed = false;
        for (Sound s : store.sounds) {
            boolean missing = !store.file(s).isFile();
            if (missing != s.missing) {
                s.missing = missing;
                changed = true;
            }
        }
        if (changed) rebuildGrid();
    }

    @Override protected void onPause() {
        super.onPause();
        prefs.edit().putInt(PREF_MASTER, masterPct).apply();
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        for (Sheet s : new ArrayList<>(openSheets)) s.dismiss();
        engine.release();
        io.shutdown();
        super.onDestroy();
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        boolean now = isCompact(c);
        if (now != compact) {
            compact = now;
            buildUi();
        }
    }

    private static boolean isCompact(Configuration c) {
        return c.screenWidthDp > 0 && c.screenWidthDp < COMPACT_DP;
    }

    void track(Sheet s) {
        openSheets.add(s);
        s.onDismiss(() -> openSheets.remove(s));
    }

    // =========================================================================================
    // layout
    // =========================================================================================

    private void buildUi() {
        pads.clear();
        FrameLayout root = new FrameLayout(this);
        root.setBackground(new BgDrawable());
        // the root takes the first focus, so the search field does not grab it on start
        root.setFocusableInTouchMode(true);

        LinearLayout content = Ui.col(this);
        root.addView(content, new FrameLayout.LayoutParams(MATCH, MATCH));
        content.addView(buildTopBar(), Ui.lp(MATCH, WRAP));
        content.addView(buildSearchRow(), Ui.lp(MATCH, WRAP));

        FrameLayout body = new FrameLayout(this);
        scroll = new ScrollView(this);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(Ui.dp(28));
        scroll.setClipToPadding(false);
        grid = new PadGrid(this);
        int side = side();
        grid.setPadding(Ui.dp(side), Ui.dp(12), Ui.dp(side), Ui.dp(28));
        scroll.addView(grid, new FrameLayout.LayoutParams(MATCH, WRAP));
        body.addView(scroll, new FrameLayout.LayoutParams(MATCH, MATCH));
        emptyBox = buildEmptyBox();
        body.addView(emptyBox, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER));
        content.addView(body, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        content.addView(buildBottomBar(), Ui.margins(Ui.lp(MATCH, WRAP), side, 0, side, 16));

        snack = Ui.text(this, "", 16, Ui.TEXT, 3);
        snack.setGravity(Gravity.CENTER);
        snack.setMaxWidth(Ui.dp(640));
        snack.setPadding(Ui.dp(22), Ui.dp(12), Ui.dp(22), Ui.dp(12));
        snack.setBackground(Ui.solid(0xF2281A4D, 24, 0x40FFFFFF));
        snack.setElevation(Ui.dp(10));
        snack.setVisibility(View.GONE);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        sp.bottomMargin = Ui.dp(108);
        root.addView(snack, sp);

        addTile = new AddTile(this);
        addTile.setOnClickListener(v -> pickFiles());

        setContentView(root);
        root.requestFocus();
        rebuildGrid();
        updateModeUi();
        onPlaybackChanged();
    }

    private int side() {
        return compact ? 16 : 24;
    }

    private View buildTopBar() {
        LinearLayout bar = Ui.row(this);
        bar.setPadding(Ui.dp(side()), Ui.dp(18), Ui.dp(side()), Ui.dp(12));

        logo = new LogoView(this);
        int ls = Ui.dp(compact ? 44 : 52);
        bar.addView(logo, Ui.lp(ls, ls));

        LinearLayout titles = Ui.col(this);
        TextView title = Ui.text(this, "QuestPad", compact ? 24 : 30, Ui.TEXT, 2);
        float tw = title.getPaint().measureText("QuestPad");
        title.getPaint().setShader(new LinearGradient(0, 0, tw, 0, 0xFFD1B3FF, 0xFFFF80AB, Shader.TileMode.CLAMP));
        titles.addView(title);
        subtitle = Ui.text(this, "", 14, Ui.TEXT3, 0);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(subtitle);
        bar.addView(titles, Ui.margins(Ui.weight(1), 14, 0, 10, 0));

        TextView add = Ui.button(this, compact ? "+" : "+  Добавить", Ui.GREEN_A, Ui.GREEN_B);
        add.setContentDescription("Добавить звук");
        add.setOnClickListener(v -> pickFiles());
        bar.addView(add, Ui.lp(WRAP, WRAP));

        TextView rec = Ui.button(this, compact ? "🎙" : "🎙  Запись", Ui.ACCENT_A, Ui.ACCENT_B);
        rec.setContentDescription("Записать звук");
        rec.setOnClickListener(v -> openRecorder());
        bar.addView(rec, Ui.margins(Ui.lp(WRAP, WRAP), 10, 0, 0, 0));

        TextView settings = Ui.circle(this, "⚙");
        settings.setContentDescription("Настройки");
        settings.setOnClickListener(v -> new SettingsSheet(this).show());
        bar.addView(settings, Ui.margins(Ui.lp(Ui.dp(46), Ui.dp(46)), 10, 0, 0, 0));

        TextView help = Ui.circle(this, "?");
        help.setContentDescription("Справка");
        help.setOnClickListener(v -> showHelp());
        bar.addView(help, Ui.margins(Ui.lp(Ui.dp(46), Ui.dp(46)), 10, 0, 0, 0));
        return bar;
    }

    private View buildSearchRow() {
        LinearLayout row = Ui.row(this);
        row.setPadding(Ui.dp(side()), 0, Ui.dp(side()), Ui.dp(4));

        FrameLayout box = new FrameLayout(this);
        search = Ui.input(this, "🔍  Поиск по названию");
        search.setPadding(Ui.dp(18), 0, Ui.dp(48), 0);
        search.setText(query);
        search.addTextChangedListener(Ui.watcher(v -> {
            if (v.equals(query)) return;
            query = v;
            rebuildGrid();
            scroll.scrollTo(0, 0);
        }));
        search.setOnEditorActionListener((v, id, e) -> {
            hideKeyboard(v);
            return true;
        });
        box.addView(search, new FrameLayout.LayoutParams(MATCH, Ui.dp(48)));

        clearSearch = Ui.text(this, "✕", 16, Ui.TEXT2, 1);
        clearSearch.setGravity(Gravity.CENTER);
        clearSearch.setContentDescription("Очистить поиск");
        clearSearch.setBackground(Ui.rippleOnly(20));
        clearSearch.setClickable(true);
        clearSearch.setFocusable(true);
        clearSearch.setOnClickListener(v -> clearSearch());
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(Ui.dp(40), Ui.dp(40), Gravity.END | Gravity.CENTER_VERTICAL);
        cp.rightMargin = Ui.dp(4);
        box.addView(clearSearch, cp);
        row.addView(box, Ui.weight(1));

        chipAll = Ui.chip(this, "Все");
        chipAll.setOnClickListener(v -> setFavOnly(false));
        row.addView(chipAll, Ui.margins(Ui.lp(WRAP, Ui.dp(44)), 12, 0, 0, 0));
        chipFav = Ui.chip(this, "★");
        chipFav.setOnClickListener(v -> setFavOnly(true));
        row.addView(chipFav, Ui.margins(Ui.lp(WRAP, Ui.dp(44)), 8, 0, 0, 0));
        return row;
    }

    private LinearLayout buildEmptyBox() {
        LinearLayout box = Ui.col(this);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(Ui.dp(32), Ui.dp(8), Ui.dp(32), Ui.dp(24));
        emptyIcon = Ui.text(this, "", 56, Ui.TEXT, 0);
        box.addView(emptyIcon, Ui.lp(WRAP, WRAP));
        emptyTitle = Ui.text(this, "", 26, Ui.TEXT, 2);
        emptyTitle.setGravity(Gravity.CENTER);
        box.addView(emptyTitle, Ui.margins(Ui.lp(WRAP, WRAP), 0, 8, 0, 0));
        emptyText = Ui.text(this, "", 17, Ui.TEXT2, 0);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setMaxWidth(Ui.dp(560));
        emptyText.setLineSpacing(Ui.dp(3), 1f);
        box.addView(emptyText, Ui.margins(Ui.lp(WRAP, WRAP), 0, 10, 0, 0));
        LinearLayout buttons = Ui.row(this);
        buttons.setGravity(Gravity.CENTER);
        emptyPrimary = Ui.button(this, "", Ui.GREEN_A, Ui.GREEN_B);
        emptySecondary = Ui.button(this, "", Ui.ACCENT_A, Ui.ACCENT_B);
        buttons.addView(emptyPrimary, Ui.lp(WRAP, WRAP));
        buttons.addView(emptySecondary, Ui.margins(Ui.lp(WRAP, WRAP), 12, 0, 0, 0));
        box.addView(buttons, Ui.margins(Ui.lp(WRAP, WRAP), 0, 22, 0, 0));
        box.setVisibility(View.GONE);
        return box;
    }

    private View buildBottomBar() {
        LinearLayout bar = Ui.row(this);
        bar.setBackground(Ui.solid(0x1FFFFFFF, 28, Ui.STROKE));
        bar.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(10), Ui.dp(8));

        LinearLayout seg = Ui.row(this);
        seg.setBackground(Ui.solid(0x38000000, 25, 0));
        seg.setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
        segMic = Ui.chip(this, compact ? "🎤" : "🎤  В микрофон");
        segMic.setContentDescription("Режим: в микрофон");
        segMic.setOnClickListener(v -> setMicMode(true));
        segNormal = Ui.chip(this, compact ? "🎧" : "🎧  Обычный");
        segNormal.setContentDescription("Режим: обычный звук");
        segNormal.setOnClickListener(v -> setMicMode(false));
        seg.addView(segMic, Ui.lp(WRAP, Ui.dp(42)));
        seg.addView(segNormal, Ui.margins(Ui.lp(WRAP, Ui.dp(42)), 4, 0, 0, 0));
        bar.addView(seg, Ui.lp(WRAP, WRAP));

        bar.addView(Ui.text(this, "🔊", 18, Ui.TEXT, 0), Ui.margins(Ui.lp(WRAP, WRAP), 14, 0, 0, 0));
        SeekBar vol = Ui.slider(this, 100, masterPct);
        vol.setContentDescription("Общая громкость");
        vol.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int p, boolean fromUser) {
                masterPct = p;
                engine.setMasterVolume(p / 100f);
            }

            @Override public void onStartTrackingTouch(SeekBar b) {}

            @Override public void onStopTrackingTouch(SeekBar b) {
                prefs.edit().putInt(PREF_MASTER, masterPct).apply();
            }
        });
        bar.addView(vol, Ui.lp(Ui.dp(compact ? 120 : 200), WRAP));

        nowPlaying = Ui.text(this, "", 16, Ui.TEXT2, 3);
        nowPlaying.setSingleLine(true);
        nowPlaying.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(nowPlaying, Ui.margins(Ui.weight(1), 10, 0, 12, 0));

        stopBtn = Ui.button(this, compact ? "⏹" : "⏹  Стоп", Ui.RED_A, Ui.RED_B);
        stopBtn.setContentDescription("Остановить все звуки");
        stopBtn.setOnClickListener(v -> engine.stopAll());
        bar.addView(stopBtn, Ui.lp(WRAP, WRAP));
        return bar;
    }

    // =========================================================================================
    // grid
    // =========================================================================================

    void rebuildGrid() {
        String q = query.trim().toLowerCase(Locale.ROOT);
        visible.clear();
        int favCount = 0;
        for (Sound s : store.sounds) {
            if (s.fav) favCount++;
            if (favOnly && !s.fav) continue;
            if (!q.isEmpty() && !s.name.toLowerCase(Locale.ROOT).contains(q)) continue;
            visible.add(s);
        }

        Map<String, PadView> old = new HashMap<>(pads);
        pads.clear();
        grid.removeAllViews();
        for (Sound s : visible) {
            PadView p = old.remove(s.id);
            if (p == null) {
                p = new PadView(this);
                p.setListener(this);
            }
            p.bind(s);
            p.setPlaying(engine.isActive(s.id));
            grid.addView(p);
            pads.put(s.id, p);
        }
        if (q.isEmpty() && !favOnly && !store.sounds.isEmpty()) grid.addView(addTile);

        int n = store.sounds.size();
        chipAll.setText(compact ? "Все " + n : "Все · " + n);
        chipFav.setText(compact ? "★ " + favCount : "★ Избранное · " + favCount);
        Ui.styleChip(chipAll, !favOnly, Ui.ACCENT_A, Ui.ACCENT_B);
        Ui.styleChip(chipFav, favOnly, 0xFFFFA000, 0xFFFF6D00);
        subtitle.setText(n == 0 ? "саундпад для Meta Quest"
                : n + " " + Ui.plural(n, "звук", "звука", "звуков") + (favCount > 0 ? "  ·  ★ " + favCount : ""));
        clearSearch.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
        updateEmptyState();
    }

    private void updateEmptyState() {
        if (!visible.isEmpty()) {
            emptyBox.setVisibility(View.GONE);
            return;
        }
        emptyBox.setVisibility(View.VISIBLE);
        if (store.sounds.isEmpty()) {
            emptyIcon.setText("🎛️");
            emptyTitle.setText("Пока нет звуков");
            emptyText.setText("Добавьте аудиофайлы (MP3, WAV, OGG, M4A, FLAC…) или запишите звук с микрофона — "
                    + "и запускайте их одним нажатием.");
            setEmptyButton(emptyPrimary, "+  Добавить звук", this::pickFiles);
            setEmptyButton(emptySecondary, "🎙  Записать", this::openRecorder);
        } else if (!query.trim().isEmpty()) {
            emptyIcon.setText("🔍");
            emptyTitle.setText("Ничего не найдено");
            emptyText.setText("Нет звуков, в названии которых есть «" + query.trim() + "»"
                    + (favOnly ? ", среди избранных." : "."));
            setEmptyButton(emptyPrimary, "Сбросить поиск", this::clearSearch);
            setEmptyButton(emptySecondary, null, null);
        } else {
            emptyIcon.setText("⭐");
            emptyTitle.setText("Нет избранных звуков");
            emptyText.setText("Откройте «⋯» на карточке звука и включите «Избранное» — "
                    + "такие звуки будут собраны здесь.");
            setEmptyButton(emptyPrimary, "Показать все", () -> setFavOnly(false));
            setEmptyButton(emptySecondary, null, null);
        }
    }

    private static void setEmptyButton(TextView b, String label, Runnable r) {
        if (label == null) {
            b.setVisibility(View.GONE);
            b.setOnClickListener(null);
            return;
        }
        b.setVisibility(View.VISIBLE);
        b.setText(label);
        b.setOnClickListener(v -> r.run());
    }

    private void setFavOnly(boolean on) {
        if (favOnly == on) return;
        favOnly = on;
        prefs.edit().putBoolean(PREF_FAV_ONLY, on).apply();
        rebuildGrid();
        scroll.scrollTo(0, 0);
    }

    private void clearSearch() {
        if (search != null) {
            search.setText("");
            hideKeyboard(search);
        }
        if (!query.isEmpty()) {
            query = "";
            rebuildGrid();
        }
    }

    void hideKeyboard(View v) {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        v.clearFocus();
    }

    // =========================================================================================
    // playback
    // =========================================================================================

    @Override public void onPlay(Sound s) {
        File f = store.file(s);
        if (!f.isFile()) {
            markMissing(s);
            snack("⚠  Файл «" + s.name + "» не найден. Удалите карточку и добавьте звук заново.");
            return;
        }
        if (engine.isActive(s.id) && tapStops) {
            engine.stop(s.id);
            return;
        }
        engine.play(s, f);
    }

    @Override public void onEdit(Sound s) {
        openEditor(s);
    }

    @Override public void onPlaybackChanged() {
        for (Map.Entry<String, PadView> e : pads.entrySet()) e.getValue().setPlaying(engine.isActive(e.getKey()));
        if (editSheet != null) editSheet.preview.setPlaying(engine.isActive(PREVIEW_ID));

        List<String> names = engine.activeNames(PREVIEW_ID);
        boolean any = !names.isEmpty();
        logo.setActive(any);
        if (!any) {
            nowPlaying.setText(engine.isMicMode() ? "Тишина  ·  звук пойдёт в микрофон" : "Тишина");
            nowPlaying.setTextColor(Ui.TEXT3);
        } else {
            String first = names.get(names.size() - 1); // the newest one
            nowPlaying.setText(names.size() == 1 ? "▶  " + first : "▶  " + first + "  и ещё " + (names.size() - 1));
            nowPlaying.setTextColor(Ui.TEXT);
        }
        styleStop(any);
    }

    /** "Stop" is a bright red button while something plays and a quiet one otherwise. */
    private void styleStop(boolean active) {
        if (stopBtn.isEnabled() == active && stopBtn.getTag() != null) return;
        stopBtn.setTag(Boolean.TRUE);
        stopBtn.setEnabled(active);
        stopBtn.setBackground(Ui.ripple(active ? Ui.grad(Ui.RED_A, Ui.RED_B, 23) : Ui.solid(Ui.SURFACE, 23, Ui.STROKE)));
        stopBtn.setTextColor(active ? Ui.TEXT : Ui.TEXT3);
        stopBtn.setElevation(active ? Ui.dp(3) : 0);
    }

    @Override public void onProgress(String id, float fraction) {
        if (PREVIEW_ID.equals(id)) {
            if (editSheet != null) editSheet.preview.setProgress(fraction);
            return;
        }
        PadView p = pads.get(id);
        if (p != null) p.setProgress(fraction);
    }

    @Override public void onPlaybackError(Sound s) {
        Sound real = store.byId(PREVIEW_ID.equals(s.id) && editSheet != null ? editSheet.sound.id : s.id);
        if (real != null && !store.file(real).isFile()) {
            markMissing(real);
            snack("⚠  Файл «" + real.name + "» не найден.");
        } else {
            snack("⚠  Не удалось воспроизвести «" + s.name + "». Возможно, формат не поддерживается.");
        }
    }

    private void markMissing(Sound s) {
        if (s.missing) return;
        s.missing = true;
        PadView p = pads.get(s.id);
        if (p != null) p.invalidate();
    }

    void setMicMode(boolean on) {
        if (engine.isMicMode() != on) {
            engine.setMicMode(on);
            prefs.edit().putBoolean(PREF_MIC, on).apply();
            setVolumeControlStream(on ? AudioManager.STREAM_VOICE_CALL : AudioManager.STREAM_MUSIC);
            snack(on ? "🎤  Режим микрофона: звук идёт как голос звонка через динамики"
                    : "🎧  Обычный режим: звук играет как музыка");
        }
        updateModeUi();
        onPlaybackChanged();
    }

    private void updateModeUi() {
        boolean mic = engine.isMicMode();
        styleSegment(segMic, mic, Ui.ACCENT_A, Ui.ACCENT_B);
        styleSegment(segNormal, !mic, Ui.GREEN_B, Ui.ACCENT_A);
    }

    private static void styleSegment(TextView t, boolean on, int a, int b) {
        t.setBackground(on ? Ui.ripple(Ui.grad(a, b, 21)) : Ui.rippleOnly(21));
        t.setTextColor(on ? Ui.TEXT : Ui.TEXT2);
        t.setSelected(on);
    }

    void setOverlap(boolean on) {
        engine.setOverlap(on);
        prefs.edit().putBoolean(PREF_OVERLAP, on).apply();
    }

    void setTapStops(boolean on) {
        tapStops = on;
        prefs.edit().putBoolean(PREF_TAP_STOPS, on).apply();
    }

    void setBoost(int db) {
        engine.setBoostDb(db);
        prefs.edit().putInt(PREF_BOOST, db).apply();
    }

    void setGateMic(boolean on) {
        engine.setGateMic(on);
        prefs.edit().putBoolean(PREF_GATE_MIC, on).apply();
    }

    void setMaxCallVolume(boolean on) {
        engine.setMaxCallVolume(on);
        prefs.edit().putBoolean(PREF_MAX_VOLUME, on).apply();
    }

    private static int clampPct(int v) {
        return Math.max(0, Math.min(100, v));
    }

    // =========================================================================================
    // editing
    // =========================================================================================

    private void openEditor(Sound s) {
        if (editSheet != null) return;
        EditSheet e = new EditSheet(this, s);
        editSheet = e;
        e.sheet.onDismiss(() -> {
            engine.stop(PREVIEW_ID);
            if (editSheet == e) editSheet = null;
        });
        e.show();
    }

    void onSoundEdited(Sound s) {
        store.save();
        engine.refresh(s);
        rebuildGrid();
        snack("✓  Сохранено");
    }

    void moveSound(Sound s, int delta) {
        if (store.move(s, delta)) {
            store.save();
            rebuildGrid();
        }
    }

    void confirmDelete(Sound s, Sheet parent) {
        Sheet c = new Sheet(this, "Удалить звук?");
        c.para("«" + s.name + "» будет удалён из QuestPad вместе с файлом. Отменить это будет нельзя.");
        c.ghostAction("Отмена", c::dismiss);
        c.action("🗑  Удалить", Ui.RED_A, Ui.RED_B, () -> {
            c.dismiss();
            if (parent != null) parent.dismiss();
            engine.stop(s.id);
            store.remove(s);
            store.save();
            rebuildGrid();
            snack("🗑  «" + s.name + "» удалён");
        });
        c.show();
    }

    // =========================================================================================
    // adding sounds
    // =========================================================================================

    private void pickFiles() {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastPickAt < 1200) return; // a double click would open two pickers
        lastPickAt = now;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "video/*", "application/ogg", "application/octet-stream"});
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            startActivityForResult(i, REQ_PICK);
        } catch (ActivityNotFoundException e) {
            Intent g = new Intent(Intent.ACTION_GET_CONTENT);
            g.addCategory(Intent.CATEGORY_OPENABLE);
            g.setType("audio/*");
            g.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            try {
                startActivityForResult(Intent.createChooser(g, "Выберите звуки"), REQ_PICK);
            } catch (ActivityNotFoundException e2) {
                snack("⚠  На устройстве нет приложения для выбора файлов");
            }
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != REQ_PICK || result != RESULT_OK || data == null) return;
        List<Uri> uris = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) addUnique(uris, clip.getItemAt(i).getUri());
        }
        addUnique(uris, data.getData());
        importUris(uris, null, false);
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        List<Uri> uris = new ArrayList<>();
        if (Intent.ACTION_SEND.equals(action)) {
            addUnique(uris, streamExtra(intent));
            if (uris.isEmpty()) addClip(uris, intent.getClipData());
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            List<Uri> list = streamListExtra(intent);
            if (list != null) for (Uri u : list) addUnique(uris, u);
            if (uris.isEmpty()) addClip(uris, intent.getClipData());
        } else if (Intent.ACTION_VIEW.equals(action)) {
            addUnique(uris, intent.getData());
        } else {
            return;
        }
        setIntent(new Intent(Intent.ACTION_MAIN)); // handled once, not again after a restart
        if (uris.isEmpty()) {
            snack("⚠  Не удалось получить файл");
            return;
        }
        importUris(uris, null, false);
    }

    private static void addClip(List<Uri> uris, ClipData clip) {
        if (clip == null) return;
        for (int i = 0; i < clip.getItemCount(); i++) addUnique(uris, clip.getItemAt(i).getUri());
    }

    private static void addUnique(List<Uri> uris, Uri u) {
        if (u != null && !uris.contains(u)) uris.add(u);
    }

    @SuppressWarnings("deprecation")
    private static Uri streamExtra(Intent i) {
        try {
            if (Build.VERSION.SDK_INT >= 33) return i.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
            Parcelable p = i.getParcelableExtra(Intent.EXTRA_STREAM);
            return p instanceof Uri ? (Uri) p : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private static List<Uri> streamListExtra(Intent i) {
        try {
            if (Build.VERSION.SDK_INT >= 33) return i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri.class);
            ArrayList<Parcelable> list = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (list == null) return null;
            List<Uri> out = new ArrayList<>();
            for (Parcelable p : list) if (p instanceof Uri) out.add((Uri) p);
            return out;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Copies the files in the background; names may be null or hold a name per uri. */
    private void importUris(List<Uri> uris, List<String> names, boolean releasePermission) {
        if (uris.isEmpty()) return;
        batchTotal += uris.size();
        showImportProgress();
        final Context app = getApplicationContext();
        final File dir = store.dir;
        for (int i = 0; i < uris.size(); i++) {
            final Uri uri = uris.get(i);
            final String name = names == null ? null : names.get(i);
            io.execute(() -> {
                Sound s = null;
                String error = null;
                try {
                    s = SoundStore.importUri(app, dir, uri, name);
                } catch (SoundStore.ImportException e) {
                    error = e.getMessage();
                } catch (SecurityException e) {
                    error = "нет доступа к файлу";
                } catch (IOException e) {
                    String m = String.valueOf(e.getMessage());
                    error = m.contains("ENOSPC") || m.contains("space") ? "не хватает места" : "ошибка чтения файла";
                } catch (RuntimeException e) {
                    error = "ошибка чтения файла";
                }
                if (releasePermission) {
                    try {
                        app.getContentResolver().releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    } catch (RuntimeException ignored) {
                        // there was no such permission
                    }
                }
                final Sound result = s;
                final String err = error;
                main.post(() -> {
                    if (!isDestroyed()) onImported(result, err);
                });
            });
        }
    }

    private void onImported(Sound s, String error) {
        batchDone++;
        if (s != null) {
            s.color = store.nextColor();
            s.emoji = store.nextEmoji();
            store.add(s);
            store.save();
            batchOk++;
            batchLast = s;
        } else if (error != null) {
            batchError = error;
        }
        if (batchDone < batchTotal) {
            if (s != null) rebuildGrid();
            showImportProgress();
            return;
        }

        int fail = batchTotal - batchOk;
        String msg;
        if (fail == 0) {
            msg = batchOk == 1 ? "✓  Добавлен «" + batchLast.name + "»"
                    : "✓  Добавлено " + batchOk + " " + Ui.plural(batchOk, "звук", "звука", "звуков");
        } else if (batchOk == 0) {
            msg = "⚠  Не удалось добавить" + (fail == 1 ? "" : " " + fail + " " + Ui.plural(fail, "файл", "файла", "файлов"))
                    + (batchError != null ? ": " + batchError : "");
        } else {
            msg = "✓  Добавлено " + batchOk + ", не удалось " + fail + (batchError != null ? " (" + batchError + ")" : "");
        }
        boolean added = batchOk > 0;
        batchTotal = batchDone = batchOk = 0;
        batchError = null;
        batchLast = null;
        if (added && (favOnly || !query.isEmpty())) {
            // show the new sounds even if a filter was on
            favOnly = false;
            prefs.edit().putBoolean(PREF_FAV_ONLY, false).apply();
            clearSearch();
        }
        rebuildGrid();
        snack(msg);
        if (added) scroll.post(() -> scroll.smoothScrollTo(0, grid.getHeight()));
    }

    private void showImportProgress() {
        int left = batchTotal - batchDone;
        if (left <= 0) return;
        showSnack(batchTotal == 1 ? "⏳  Добавляю звук…" : "⏳  Добавляю звуки: " + batchDone + " из " + batchTotal, 0);
    }

    /** Sounds from v1 were links to files; v2 copies them into the app. */
    private void migrateV1() {
        if (prefs.getBoolean(PREF_MIGRATED, false)) return;
        prefs.edit().putBoolean(PREF_MIGRATED, true).apply();
        String raw = getSharedPreferences("pad", MODE_PRIVATE).getString("list", null);
        if (raw == null) return;
        List<Uri> uris = new ArrayList<>();
        List<String> names = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(raw);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String u = o.optString("u", "");
                if (u.isEmpty()) continue;
                Uri uri = Uri.parse(u);
                if (uris.contains(uri)) continue;
                uris.add(uri);
                names.add(o.optString("n", ""));
            }
        } catch (Exception ignored) {
            return;
        }
        importUris(uris, names, true);
    }

    /** Sounds recovered from files, or added by v1 of the list format, may lack a length. */
    private void probeUnknownDurations() {
        for (Sound s : store.sounds) {
            if (s.durationMs > 0 || s.missing) continue;
            final String id = s.id;
            final File f = store.file(s);
            io.execute(() -> {
                int d = SoundStore.probeDuration(f);
                if (d <= 0) return;
                main.post(() -> {
                    if (isDestroyed()) return;
                    Sound cur = store.byId(id);
                    if (cur == null || cur.durationMs > 0) return;
                    cur.durationMs = d;
                    store.save();
                    PadView p = pads.get(id);
                    if (p != null) p.bind(cur);
                });
            });
        }
    }

    // =========================================================================================
    // recording
    // =========================================================================================

    void openRecorder() {
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_MICROPHONE)) {
            snack("⚠  На устройстве нет микрофона");
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            showRecorder();
        } else {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
        }
    }

    private void showRecorder() {
        if (recordSheet != null) return;
        RecordSheet r = new RecordSheet(this);
        recordSheet = r;
        r.sheet.onDismiss(() -> {
            if (recordSheet == r) recordSheet = null;
        });
        r.show();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != REQ_MIC) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            showRecorder();
        } else if (!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            offerPermissionSettings();
        } else {
            snack("🎙  Без доступа к микрофону запись невозможна");
        }
    }

    private void offerPermissionSettings() {
        Sheet s = new Sheet(this, "Нужен доступ к микрофону");
        s.para("Чтобы записывать звуки, разрешите QuestPad доступ к микрофону в настройках приложения "
                + "(Разрешения → Микрофон).");
        s.ghostAction("Не сейчас", s::dismiss);
        s.action("Открыть настройки", Ui.ACCENT_A, Ui.ACCENT_B, () -> {
            s.dismiss();
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null)));
            } catch (ActivityNotFoundException e) {
                snack("Откройте Настройки → Приложения → QuestPad → Разрешения");
            }
        });
        s.show();
    }

    void onRecorded(File f) {
        showSnack("⏳  Сохраняю запись…", 0);
        io.execute(() -> {
            int d = f.length() > 0 ? SoundStore.probeDuration(f) : -1;
            main.post(() -> {
                if (isDestroyed()) return; // the file is cleaned up on the next start
                if (d <= 0) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                    snack("⚠  Запись не получилась — слишком короткая. Попробуйте ещё раз.");
                    return;
                }
                Sound s = SoundStore.newSound(store.nextRecordingName(), f, d);
                s.emoji = "🎙️";
                s.color = store.nextColor();
                store.add(s);
                store.save();
                if (favOnly || !query.isEmpty()) {
                    favOnly = false;
                    prefs.edit().putBoolean(PREF_FAV_ONLY, false).apply();
                    clearSearch();
                }
                rebuildGrid();
                snack("✓  Запись сохранена — можно дать ей имя и обрезать");
                scroll.post(() -> scroll.smoothScrollTo(0, grid.getHeight()));
                openEditor(s);
            });
        });
    }

    // =========================================================================================
    // help
    // =========================================================================================

    void showHelp() {
        Sheet h = new Sheet(this, "Как пользоваться");
        h.section("Добавить звук");
        h.para("Нажмите «+ Добавить» и выберите один или несколько аудиофайлов: MP3, WAV, OGG, M4A, FLAC и другие. "
                + "Файлы копируются внутрь приложения, поэтому звук не пропадёт, если оригинал удалить или переместить. "
                + "Свой звук можно записать кнопкой «🎙 Запись».");
        h.section("Играть звук");
        h.para("Нажмите на карточку — звук заиграет, повторное нажатие остановит его. «⏹ Стоп» внизу выключает всё сразу. "
                + "Значок «⋯» на карточке (или долгое нажатие) открывает настройки звука: название, иконка, цвет, "
                + "громкость, обрезка, повтор, избранное и порядок.");
        h.section("Звук в микрофон");
        h.para("Quest не разрешает приложениям подменять сигнал микрофона — для этого нужен root. Поэтому в режиме "
                + "«🎤 В микрофон» QuestPad играет звук как голос звонка, громко через динамики шлема, и микрофон его "
                + "подхватывает. Собеседники услышат звук, но тише и с эхом комнаты.");
        h.para("Советы: прибавьте громкость шлема, пока звук играет (в этом режиме кнопки громкости меняют громкость "
                + "звонка), включите «Громкость на максимум» и усиление в настройках. Если в игре или Discord включено "
                + "шумоподавление, оно может глушить звук — отключите его или попробуйте режим «🎧 Обычный».");
        h.section("Клавиатура");
        h.para("1–9 — первые девять звуков на экране, пробел — остановить всё.");
        h.action("Понятно", Ui.ACCENT_A, Ui.ACCENT_B, h::dismiss);
        h.show();
    }

    // =========================================================================================
    // keys and back
    // =========================================================================================

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (!(getCurrentFocus() instanceof EditText)) {
            if (keyCode >= KeyEvent.KEYCODE_1 && keyCode <= KeyEvent.KEYCODE_9) {
                int i = keyCode - KeyEvent.KEYCODE_1;
                if (i < visible.size()) {
                    if (event.getRepeatCount() == 0) onPlay(visible.get(i));
                    return true;
                }
            }
            if (keyCode == KeyEvent.KEYCODE_SPACE || keyCode == KeyEvent.KEYCODE_MEDIA_STOP) {
                engine.stopAll();
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (!query.isEmpty() || (search != null && search.hasFocus())) {
            clearSearch();
            return;
        }
        super.onBackPressed();
    }

    // =========================================================================================
    // messages
    // =========================================================================================

    private final Runnable hideSnack = new Runnable() {
        @Override public void run() {
            if (snack == null) return;
            snack.animate().alpha(0f).translationY(Ui.dp(14)).setDuration(220).withEndAction(() -> {
                if (snack.getAlpha() == 0f) snack.setVisibility(View.GONE);
            });
        }
    };

    void snack(String message) {
        showSnack(message, 3200);
    }

    /** Shows a message pill; ms == 0 keeps it until the next message. */
    private void showSnack(String message, long ms) {
        if (snack == null) return;
        main.removeCallbacks(hideSnack);
        snack.animate().cancel();
        snack.setText(message);
        if (snack.getVisibility() != View.VISIBLE) {
            snack.setVisibility(View.VISIBLE);
            snack.setAlpha(0f);
            snack.setTranslationY(Ui.dp(14));
        }
        snack.animate().alpha(1f).translationY(0f).setDuration(180);
        if (ms > 0) main.postDelayed(hideSnack, ms);
    }
}
