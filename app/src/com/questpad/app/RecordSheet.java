package com.questpad.app;

import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.File;

/** Records a new sound from the headset microphone. */
final class RecordSheet {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int MAX_MS = 5 * 60 * 1000;
    private static final long TICK_MS = 50;
    private static final String HINT = "Нажмите «Начать запись» и говорите в микрофон шлема. Запись — до 5 минут.";

    final Sheet sheet;
    private final MainActivity a;
    private final TextView status, timer, mainBtn;
    private final LevelView level;
    private final Handler h = new Handler(Looper.getMainLooper());
    private MediaRecorder rec;
    private File file;
    private long startedAt;
    private boolean recording;

    RecordSheet(MainActivity a) {
        this.a = a;
        sheet = new Sheet(a, "Запись с микрофона");
        sheet.dialog.setCanceledOnTouchOutside(false);
        status = sheet.para(HINT);
        timer = Ui.text(a, "0:00.0", 54, Ui.TEXT, 2);
        timer.setGravity(Gravity.CENTER);
        sheet.body.addView(timer, Ui.margins(Ui.lp(MATCH, WRAP), 0, 18, 0, 6));
        level = new LevelView(a);
        sheet.body.addView(level, Ui.margins(Ui.lp(MATCH, Ui.dp(72)), 8, 0, 8, 8));
        sheet.ghostAction("Отмена", sheet::dismiss);
        mainBtn = sheet.action("●  Начать запись", Ui.RED_A, Ui.RED_B, this::onMain);
        sheet.onDismiss(this::cancel);
    }

    void show() {
        sheet.show();
    }

    private void onMain() {
        if (recording) {
            stopAndSave();
        } else {
            start();
        }
    }

    private void start() {
        a.engine.stopAllNow();
        file = a.store.newRecordingFile();
        MediaRecorder r = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(a) : legacyRecorder();
        rec = r;
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC);
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            r.setAudioChannels(1);
            r.setAudioSamplingRate(44100);
            r.setAudioEncodingBitRate(128000);
            r.setMaxDuration(MAX_MS);
            r.setOutputFile(file.getAbsolutePath());
            r.setOnInfoListener((mr, what, extra) -> {
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) h.post(this::stopAndSave);
            });
            r.setOnErrorListener((mr, what, extra) -> h.post(() -> {
                if (rec == mr) fail("Запись прервалась. Попробуйте ещё раз.");
            }));
            r.prepare();
            r.start();
        } catch (Exception e) {
            fail("Не удалось включить микрофон. Возможно, его сейчас использует другое приложение.");
            return;
        }
        recording = true;
        startedAt = SystemClock.elapsedRealtime();
        status.setText("🔴  Идёт запись… Нажмите «Стоп», когда закончите.");
        mainBtn.setText("⏹  Стоп и сохранить");
        mainBtn.setBackground(Ui.ripple(Ui.grad(Ui.GREEN_A, Ui.GREEN_B, 23)));
        level.clear();
        h.post(tick);
    }

    @SuppressWarnings("deprecation")
    private static MediaRecorder legacyRecorder() {
        return new MediaRecorder();
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!recording || rec == null) return;
            long ms = SystemClock.elapsedRealtime() - startedAt;
            timer.setText(Ui.timeFine((int) Math.min(ms, MAX_MS)));
            int amp;
            try {
                amp = rec.getMaxAmplitude();
            } catch (RuntimeException e) {
                amp = 0;
            }
            // -48 dB .. 0 dB of full scale -> 0 .. 1
            level.push(amp <= 0 ? 0f : (float) ((20 * Math.log10(amp / 32767.0) + 48) / 48));
            h.postDelayed(this, TICK_MS);
        }
    };

    private void stopAndSave() {
        if (!recording) return;
        recording = false;
        h.removeCallbacks(tick);
        try {
            rec.stop();
        } catch (RuntimeException ignored) {
            // too short or already stopped at the time limit: the file is checked next
        }
        releaseRecorder();
        File f = file;
        file = null; // from here on the activity owns the file
        sheet.dismiss();
        a.onRecorded(f);
    }

    private void fail(String message) {
        recording = false;
        h.removeCallbacks(tick);
        releaseRecorder();
        deleteFile();
        status.setText("⚠  " + message);
        timer.setText("0:00.0");
        level.clear();
        mainBtn.setText("●  Начать запись");
        mainBtn.setBackground(Ui.ripple(Ui.grad(Ui.RED_A, Ui.RED_B, 23)));
    }

    /** The sheet was closed: drop an unfinished recording. */
    private void cancel() {
        h.removeCallbacks(tick);
        if (recording) {
            recording = false;
            try {
                rec.stop();
            } catch (RuntimeException ignored) {
                // nothing was recorded
            }
        }
        releaseRecorder();
        deleteFile();
    }

    private void releaseRecorder() {
        if (rec == null) return;
        try {
            rec.release();
        } catch (RuntimeException ignored) {
            // already released
        }
        rec = null;
    }

    private void deleteFile() {
        if (file == null) return;
        //noinspection ResultOfMethodCallIgnored
        file.delete();
        file = null;
    }
}
