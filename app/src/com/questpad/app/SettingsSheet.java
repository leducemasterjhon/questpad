package com.questpad.app;

import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** App settings. Every change applies at once. */
final class SettingsSheet {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    final Sheet sheet;
    private final MainActivity a;
    private final LinearLayout micCard, normalCard;
    private final TextView boostLabel;

    SettingsSheet(MainActivity a) {
        this.a = a;
        sheet = new Sheet(a, "Настройки");

        sheet.section("Куда играть звук");
        LinearLayout cards = Ui.row(a);
        cards.setBaselineAligned(false);
        micCard = card("🎤  В микрофон",
                "Звук громко играет через динамики, и микрофон его подхватывает. "
                        + "Для Discord, VRChat, Rec Room и других.");
        normalCard = card("🎧  Обычный",
                "Звук играет как музыка: чище и приятнее для вас, но в микрофон попадает слабо.");
        micCard.setOnClickListener(v -> {
            a.setMicMode(true);
            markMode();
        });
        normalCard.setOnClickListener(v -> {
            a.setMicMode(false);
            markMode();
        });
        cards.addView(micCard, new LinearLayout.LayoutParams(0, MATCH, 1f));
        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(0, MATCH, 1f);
        second.leftMargin = Ui.dp(12);
        cards.addView(normalCard, second);
        sheet.body.addView(cards, Ui.margins(Ui.lp(MATCH, WRAP), 0, 0, 0, 12));
        markMode();

        sheet.switchRow("📢  Громкость на максимум",
                "В режиме микрофона громкость поднимается до максимума, пока играет звук, а потом возвращается",
                a.prefs.getBoolean(MainActivity.PREF_MAX_VOLUME, false), a::setMaxCallVolume);

        sheet.switchRow("🔇  Тишина в микрофоне между звуками",
                "Пока звук не играет, микрофон выключен: шумы комнаты и ваш голос не слышны. "
                        + "Во время звука микрофон включается, поэтому громкий шум рядом всё равно может попасть",
                a.prefs.getBoolean(MainActivity.PREF_GATE_MIC, false), a::setGateMic);

        sheet.section("Воспроизведение");
        sheet.switchRow("Несколько звуков сразу", "Новый звук не прерывает те, что уже играют",
                a.prefs.getBoolean(MainActivity.PREF_OVERLAP, true), a::setOverlap);
        sheet.switchRow("Повторное нажатие — стоп",
                "Нажатие на играющую карточку останавливает звук, иначе он начинается заново",
                a.prefs.getBoolean(MainActivity.PREF_TAP_STOPS, true), a::setTapStops);

        sheet.section("Усиление громкости");
        LinearLayout row = Ui.row(a);
        int boost = a.prefs.getInt(MainActivity.PREF_BOOST, 0);
        SeekBar bar = Ui.slider(a, 15, boost);
        bar.setContentDescription("Усиление громкости");
        row.addView(bar, Ui.weight(1));
        boostLabel = Ui.text(a, "", 17, Ui.TEXT, 1);
        boostLabel.setGravity(Gravity.END);
        row.addView(boostLabel, Ui.margins(Ui.lp(Ui.dp(84), WRAP), 8, 0, 0, 0));
        sheet.body.addView(row, Ui.lp(MATCH, WRAP));
        sheet.para("Делает громче все звуки, особенно полезно для режима микрофона. "
                + "Слишком сильное усиление может хрипеть.");
        showBoost(boost);
        Ui.onChange(bar, p -> {
            a.setBoost(p);
            showBoost(p);
        });

        sheet.section("О приложении");
        sheet.para("QuestPad " + MainActivity.VERSION + " — саундпад для Meta Quest. "
                + "Звуки хранятся внутри приложения и никуда не отправляются.");

        sheet.ghostAction("Справка", () -> {
            sheet.dismiss();
            a.showHelp();
        });
        sheet.action("Готово", Ui.ACCENT_A, Ui.ACCENT_B, sheet::dismiss);
    }

    void show() {
        sheet.show();
    }

    private LinearLayout card(String title, String hint) {
        LinearLayout c = Ui.col(a);
        c.setPadding(Ui.dp(18), Ui.dp(16), Ui.dp(18), Ui.dp(16));
        c.setClickable(true);
        c.setFocusable(true);
        c.setStateListAnimator(Ui.pressAnimator());
        c.addView(Ui.text(a, title, 18, Ui.TEXT, 1));
        TextView h = Ui.text(a, hint, 14, Ui.TEXT2, 0);
        h.setLineSpacing(Ui.dp(2), 1f);
        c.addView(h, Ui.margins(Ui.lp(MATCH, WRAP), 0, 6, 0, 0));
        return c;
    }

    private void markMode() {
        boolean mic = a.engine.isMicMode();
        micCard.setBackground(Ui.ripple(mic ? Ui.grad(Ui.ACCENT_A, Ui.ACCENT_B, 20) : Ui.solid(Ui.SURFACE, 20, Ui.STROKE)));
        normalCard.setBackground(Ui.ripple(!mic ? Ui.grad(Ui.GREEN_B, Ui.ACCENT_A, 20) : Ui.solid(Ui.SURFACE, 20, Ui.STROKE)));
        micCard.setSelected(mic);
        normalCard.setSelected(!mic);
    }

    private void showBoost(int db) {
        boostLabel.setText(db == 0 ? "выкл." : "+" + db + " дБ");
        boostLabel.setTextColor(db >= 10 ? Ui.GOLD : Ui.TEXT);
    }
}
