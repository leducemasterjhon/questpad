package com.questpad.app;

import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;
import java.util.Locale;

/** Editor for one sound: name, icon, colour, volume, trim, loop, favourite, order and delete. */
final class EditSheet {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    /** Shortest part of a sound that trimming can leave. */
    private static final int MIN_LEN_MS = 100;

    final Sheet sheet;
    final PadView preview;
    final Sound sound;
    /** Edited copy; it also plays as the preview, under its own id. */
    private final Sound draft;
    private final MainActivity a;

    private final EditText name;
    private final TextView warn;
    private final FlowLayout emojiBox;
    private final FlowLayout colorBox;
    private final TextView volLabel;
    private SeekBar startBar, endBar;
    private TextView startLabel, endLabel, lengthLabel;
    private final TextView up, down, posLabel;

    EditSheet(MainActivity a, Sound s) {
        this.a = a;
        sound = s;
        draft = s.copy();
        draft.id = MainActivity.PREVIEW_ID;
        sheet = new Sheet(a, "Настройка звука");
        sheet.dialog.setCanceledOnTouchOutside(false);
        LinearLayout body = sheet.body;

        // ---- preview card and name ----
        LinearLayout top = Ui.row(a);
        top.setGravity(Gravity.TOP);
        preview = new PadView(a);
        preview.setShowEdit(false);
        preview.setContentDescription("Прослушать");
        preview.bind(draft);
        preview.setListener(new PadView.Listener() {
            @Override public void onPlay(Sound x) {
                togglePreview();
            }

            @Override public void onEdit(Sound x) {
                togglePreview();
            }
        });
        top.addView(preview, Ui.margins(Ui.lp(Ui.dp(196), Ui.dp(156)), 2, 6, 0, 6));

        LinearLayout right = Ui.col(a);
        right.addView(small("Название"));
        name = Ui.input(a, "Название звука");
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        name.setText(s.name);
        name.addTextChangedListener(Ui.watcher(v -> {
            String n = v.trim();
            draft.name = n.isEmpty() ? sound.name : n;
            preview.bind(draft);
        }));
        name.setOnEditorActionListener((v, id, e) -> {
            a.hideKeyboard(v);
            return true;
        });
        right.addView(name, Ui.margins(Ui.lp(MATCH, Ui.dp(50)), 0, 6, 0, 0));
        right.addView(Ui.text(a, info(), 14, Ui.TEXT3, 0), Ui.margins(Ui.lp(MATCH, WRAP), 2, 10, 0, 0));
        right.addView(Ui.text(a, "▶  Нажмите на карточку, чтобы прослушать", 14, Ui.TEXT2, 0),
                Ui.margins(Ui.lp(MATCH, WRAP), 2, 6, 0, 0));
        warn = Ui.text(a, "⚠  Файл звука не найден. Удалите карточку и добавьте звук заново.", 14, 0xFFFF8A80, 1);
        warn.setVisibility(s.missing ? View.VISIBLE : View.GONE);
        right.addView(warn, Ui.margins(Ui.lp(MATCH, WRAP), 2, 8, 0, 0));
        top.addView(right, Ui.margins(Ui.weight(1), 18, 0, 0, 0));
        body.addView(top, Ui.lp(MATCH, WRAP));

        // ---- icon ----
        sheet.section("Иконка");
        emojiBox = new FlowLayout(a, Ui.dp(8), Ui.dp(8));
        for (String e : Ui.EMOJI) {
            TextView t = Ui.text(a, e, 24, Ui.TEXT, 0);
            t.setGravity(Gravity.CENTER);
            t.setIncludeFontPadding(false);
            t.setTag(e);
            t.setContentDescription(e);
            t.setClickable(true);
            t.setFocusable(true);
            t.setStateListAnimator(Ui.pressAnimator());
            t.setOnClickListener(v -> {
                draft.emoji = e;
                preview.bind(draft);
                markEmoji();
            });
            emojiBox.addView(t, new ViewGroup.LayoutParams(Ui.dp(50), Ui.dp(50)));
        }
        body.addView(emojiBox, Ui.lp(MATCH, WRAP));

        // ---- colour ----
        sheet.section("Цвет");
        colorBox = new FlowLayout(a, Ui.dp(6), Ui.dp(8));
        for (int i = 0; i < Ui.PALETTE.length; i++) {
            final int index = i;
            View v = new View(a);
            v.setContentDescription("Цвет " + (i + 1));
            v.setClickable(true);
            v.setFocusable(true);
            v.setStateListAnimator(Ui.pressAnimator());
            v.setOnClickListener(x -> {
                draft.color = index;
                preview.bind(draft);
                markColors();
                markEmoji();
            });
            colorBox.addView(v, new ViewGroup.LayoutParams(Ui.dp(42), Ui.dp(42)));
        }
        body.addView(colorBox, Ui.margins(Ui.lp(MATCH, WRAP), 2, 0, 0, 0));
        markEmoji();
        markColors();

        // ---- volume ----
        sheet.section("Громкость");
        LinearLayout vrow = Ui.row(a);
        SeekBar vol = Ui.slider(a, 200, Math.round(draft.volume * 100));
        vol.setContentDescription("Громкость звука");
        vrow.addView(vol, Ui.weight(1));
        volLabel = Ui.text(a, "", 17, Ui.TEXT, 1);
        volLabel.setGravity(Gravity.END);
        vrow.addView(volLabel, Ui.margins(Ui.lp(Ui.dp(72), WRAP), 8, 0, 0, 0));
        body.addView(vrow, Ui.lp(MATCH, WRAP));
        body.addView(small("Больше 100 % — дополнительное усиление этого звука"));
        updateVolume();
        Ui.onChange(vol, p -> {
            draft.volume = p / 100f;
            updateVolume();
            a.engine.refresh(draft);
        });

        // ---- trim ----
        sheet.section("Обрезка");
        if (draft.durationMs >= 3 * MIN_LEN_MS) {
            int steps = draft.durationMs / 10;
            startBar = Ui.slider(a, steps, Math.min(steps, draft.startMs / 10));
            endBar = Ui.slider(a, steps, draft.endMs > 0 ? Math.min(steps, draft.endMs / 10) : steps);
            // the part that is kept is pink on both sliders
            startBar.setProgressTintList(android.content.res.ColorStateList.valueOf(0x66FFFFFF));
            startBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT_B));
            startBar.setContentDescription("Начало звука");
            endBar.setContentDescription("Конец звука");
            startLabel = Ui.text(a, "", 16, Ui.TEXT, 1);
            endLabel = Ui.text(a, "", 16, Ui.TEXT, 1);
            body.addView(trimRow("Начало", startBar, startLabel), Ui.lp(MATCH, WRAP));
            body.addView(trimRow("Конец", endBar, endLabel), Ui.margins(Ui.lp(MATCH, WRAP), 0, 6, 0, 0));
            LinearLayout info = Ui.row(a);
            lengthLabel = Ui.text(a, "", 15, Ui.TEXT2, 0);
            info.addView(lengthLabel, Ui.weight(1));
            TextView reset = Ui.ghost(a, "Сбросить");
            reset.setOnClickListener(v -> resetTrim());
            info.addView(reset, Ui.lp(WRAP, WRAP));
            body.addView(info, Ui.margins(Ui.lp(MATCH, WRAP), 0, 4, 0, 0));
            Ui.onChange(startBar, this::onStartMoved);
            Ui.onChange(endBar, this::onEndMoved);
            updateTrim();
        } else {
            sheet.para(draft.durationMs > 0 ? "Звук слишком короткий, чтобы его обрезать."
                    : "Обрезка недоступна: не удалось узнать длину звука.");
        }

        // ---- playback ----
        sheet.section("Воспроизведение");
        sheet.switchRow("🔁  Повтор", "Играет по кругу, пока его не остановят", draft.loop, v -> {
            draft.loop = v;
            preview.bind(draft);
        });
        sheet.switchRow("★  Избранное", "Показывать во вкладке «★ Избранное»", draft.fav, v -> {
            draft.fav = v;
            preview.bind(draft);
        });

        // ---- order ----
        sheet.section("Порядок");
        LinearLayout orow = Ui.row(a);
        up = Ui.ghost(a, "←  Раньше");
        up.setOnClickListener(v -> move(-1));
        down = Ui.ghost(a, "Позже  →");
        down.setOnClickListener(v -> move(1));
        posLabel = Ui.text(a, "", 15, Ui.TEXT3, 0);
        orow.addView(up, Ui.lp(WRAP, WRAP));
        orow.addView(down, Ui.margins(Ui.lp(WRAP, WRAP), 10, 0, 0, 0));
        orow.addView(posLabel, Ui.margins(Ui.weight(1), 16, 0, 0, 0));
        body.addView(orow, Ui.lp(MATCH, WRAP));
        updatePosition();

        // ---- actions ----
        TextView del = Ui.ghost(a, "🗑  Удалить");
        del.setTextColor(0xFFFF8A80);
        del.setOnClickListener(v -> a.confirmDelete(sound, sheet));
        sheet.actions.addView(del, Ui.lp(WRAP, WRAP));
        sheet.actions.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        sheet.ghostAction("Отмена", sheet::dismiss);
        sheet.action("✓  Сохранить", Ui.ACCENT_A, Ui.ACCENT_B, this::save);
    }

    void show() {
        sheet.show();
    }

    // ---- actions ---------------------------------------------------------------------------

    private void save() {
        String n = name.getText().toString().trim().replaceAll("\\s+", " ");
        draft.name = n.isEmpty() ? sound.name : n;
        sound.apply(draft);
        sheet.dismiss();
        a.onSoundEdited(sound);
    }

    private void togglePreview() {
        if (a.engine.isActive(MainActivity.PREVIEW_ID)) {
            a.engine.stop(MainActivity.PREVIEW_ID);
            return;
        }
        File f = a.store.file(draft);
        if (!f.isFile()) {
            warn.setVisibility(View.VISIBLE);
            return;
        }
        a.engine.play(draft, f);
    }

    private void move(int delta) {
        a.moveSound(sound, delta);
        updatePosition();
    }

    // ---- trim ------------------------------------------------------------------------------

    private int endMs() {
        return draft.endMs > 0 ? Math.min(draft.endMs, draft.durationMs) : draft.durationMs;
    }

    private void onStartMoved(int p) {
        int limit = Math.max(0, (endMs() - MIN_LEN_MS) / 10);
        if (p > limit) {
            startBar.setProgress(limit); // calls back with the allowed value
            return;
        }
        draft.startMs = p * 10;
        updateTrim();
    }

    private void onEndMoved(int p) {
        int steps = endBar.getMax();
        int limit = Math.min(steps, (draft.startMs + MIN_LEN_MS + 9) / 10);
        if (p < limit) {
            endBar.setProgress(limit); // calls back with the allowed value
            return;
        }
        draft.endMs = p >= steps ? 0 : p * 10;
        updateTrim();
    }

    private void resetTrim() {
        draft.startMs = 0;
        draft.endMs = 0;
        startBar.setProgress(0);
        endBar.setProgress(endBar.getMax());
        updateTrim();
    }

    private void updateTrim() {
        startLabel.setText(Ui.timeFine(draft.startMs));
        endLabel.setText(Ui.timeFine(endMs()));
        lengthLabel.setText("Будет играть " + Ui.timeFine(draft.playLengthMs()) + " из " + Ui.timeFine(draft.durationMs));
        preview.bind(draft);
    }

    private LinearLayout trimRow(String title, SeekBar bar, TextView value) {
        LinearLayout row = Ui.row(a);
        TextView t = Ui.text(a, title, 16, Ui.TEXT2, 3);
        row.addView(t, Ui.lp(Ui.dp(76), WRAP));
        row.addView(bar, Ui.weight(1));
        value.setGravity(Gravity.END);
        row.addView(value, Ui.margins(Ui.lp(Ui.dp(72), WRAP), 8, 0, 0, 0));
        return row;
    }

    // ---- look ------------------------------------------------------------------------------

    private void updateVolume() {
        int p = Math.round(draft.volume * 100);
        volLabel.setText(p + " %");
        volLabel.setTextColor(p > 100 ? Ui.GOLD : Ui.TEXT);
    }

    private void updatePosition() {
        int i = a.store.sounds.indexOf(sound);
        int n = a.store.sounds.size();
        posLabel.setText(i < 0 ? "" : "Место " + (i + 1) + " из " + n);
        setEnabled(up, i > 0);
        setEnabled(down, i >= 0 && i < n - 1);
    }

    private static void setEnabled(View v, boolean on) {
        v.setEnabled(on);
        v.setAlpha(on ? 1f : 0.4f);
    }

    private void markEmoji() {
        int[] c = Ui.colors(draft.color);
        for (int i = 0; i < emojiBox.getChildCount(); i++) {
            View v = emojiBox.getChildAt(i);
            boolean on = draft.emoji.equals(v.getTag());
            v.setBackground(Ui.ripple(on ? Ui.grad(c[0], c[1], 16) : Ui.solid(Ui.SURFACE, 16, 0)));
        }
    }

    private void markColors() {
        int selected = Math.floorMod(draft.color, Ui.PALETTE.length);
        for (int i = 0; i < colorBox.getChildCount(); i++) {
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, Ui.PALETTE[i]);
            g.setShape(GradientDrawable.OVAL);
            if (i == selected) {
                g.setStroke(Ui.dp(4), Ui.TEXT);
            } else {
                g.setStroke(Math.max(1, Ui.dp(1)), 0x33FFFFFF);
            }
            colorBox.getChildAt(i).setBackground(Ui.ripple(g));
        }
    }

    private TextView small(String text) {
        TextView t = Ui.text(a, text, 14, Ui.TEXT3, 0);
        t.setPadding(Ui.dp(2), Ui.dp(2), 0, 0);
        return t;
    }

    private String info() {
        long bytes = a.store.file(sound).length();
        String size = bytes >= 1024 * 1024
                ? String.format(Locale.ROOT, "%.1f МБ", bytes / 1048576f).replace('.', ',')
                : Math.max(1, bytes / 1024) + " КБ";
        String len = sound.durationMs > 0 ? Ui.timeFine(sound.durationMs) : "?";
        return "Длина " + len + "  ·  " + size;
    }
}
