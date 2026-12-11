package com.questpad.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.audiofx.LoudnessEnhancer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Plays sounds. Each sound has at most one voice; different sounds can overlap.
 *
 * <p>"Mic mode": Android does not let an app feed audio into another app's microphone. The best
 * an app can do is to play the sound as voice-call audio, loudly through the headset speakers, so
 * the microphone picks it up. The call mode is switched on only while something is playing and is
 * always switched back afterwards.
 */
final class AudioEngine {
    interface Callback {
        void onPlaybackChanged();

        void onProgress(String id, float fraction);

        void onPlaybackError(Sound s);
    }

    private static final class Voice {
        final Sound sound;
        final MediaPlayer mp = new MediaPlayer();
        LoudnessEnhancer boost;
        boolean started;
        int start;
        int end; // 0 = till the end of the file
        int duration;
        boolean manualLoop;
        long seekedAt;

        Voice(Sound s) {
            sound = s;
        }
    }

    private static final long COMM_SETTLE_MS = 250;
    private static final long COMM_HOLD_MS = 1500;
    private static final long TICK_MS = 33;
    private static final long SEEK_GRACE_MS = 150;

    private final AudioManager am;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Map<String, Voice> voices = new LinkedHashMap<>();
    private final Callback cb;

    private boolean micMode = true;
    private boolean overlap = true;
    private float master = 1f;
    private int boostDb;
    private boolean maxCallVolume;
    private int savedCallVolume = -1;

    private boolean commActive;
    private long commSince;
    private boolean ticking;
    private boolean released;

    AudioEngine(Context c, Callback cb) {
        am = (AudioManager) c.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
        this.cb = cb;
    }

    // ---- settings --------------------------------------------------------------------------

    boolean isMicMode() {
        return micMode;
    }

    /** Changing the output kind needs new players, so playing sounds are stopped. */
    void setMicMode(boolean on) {
        if (micMode == on) return;
        stopAll();
        micMode = on;
        exitCommNow();
    }

    void setOverlap(boolean on) {
        overlap = on;
    }

    void setMasterVolume(float v) {
        master = clamp(v, 0f, 1f);
        for (Voice voice : voices.values()) applyVolume(voice);
    }

    /** In mic mode, raise the call volume to the maximum while sounds play, then restore it. */
    void setMaxCallVolume(boolean on) {
        maxCallVolume = on;
        if (!on) {
            restoreCallVolume();
        } else if (commActive) {
            raiseCallVolume();
        }
    }

    void setBoostDb(int db) {
        boostDb = Math.max(0, Math.min(15, db));
        for (Voice voice : voices.values()) if (voice.started) applyBoost(voice);
    }

    // ---- state -----------------------------------------------------------------------------

    boolean isActive(String id) {
        return voices.containsKey(id);
    }

    /** Names of the sounds that are playing, except the given id (the editor preview). */
    List<String> activeNames(String exceptId) {
        List<String> names = new ArrayList<>();
        for (Voice v : voices.values()) if (!v.sound.id.equals(exceptId)) names.add(v.sound.name);
        return names;
    }

    // ---- playback --------------------------------------------------------------------------

    void play(Sound s, File file) {
        if (released) return;
        if (!overlap) {
            for (Voice v : new ArrayList<>(voices.values())) finish(v, false);
        } else {
            Voice old = voices.get(s.id);
            if (old != null) finish(old, false);
        }

        final Voice v = new Voice(s.copy());
        try {
            v.mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(micMode ? AudioAttributes.USAGE_VOICE_COMMUNICATION : AudioAttributes.USAGE_MEDIA)
                    .setContentType(micMode ? AudioAttributes.CONTENT_TYPE_SPEECH : AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            v.mp.setDataSource(file.getAbsolutePath());
        } catch (Exception e) {
            v.mp.release();
            changed();
            cb.onPlaybackError(s);
            return;
        }

        v.start = Math.max(0, s.startMs);
        v.end = s.endMs > v.start ? s.endMs : 0;
        // MediaPlayer can only loop a whole file; a trimmed loop is restarted by hand.
        v.manualLoop = s.loop && (v.start > 0 || v.end > 0);
        v.mp.setLooping(s.loop && !v.manualLoop);
        v.mp.setOnPreparedListener(p -> onPrepared(v));
        v.mp.setOnCompletionListener(p -> onCompleted(v));
        v.mp.setOnErrorListener((p, what, extra) -> {
            boolean wasCurrent = voices.get(v.sound.id) == v;
            finish(v, true);
            if (wasCurrent) cb.onPlaybackError(v.sound);
            return true;
        });

        voices.put(v.sound.id, v);
        if (micMode) enterComm();
        try {
            v.mp.prepareAsync();
        } catch (IllegalStateException e) {
            finish(v, true);
            cb.onPlaybackError(s);
            return;
        }
        changed();
    }

    void stop(String id) {
        Voice v = voices.get(id);
        if (v != null) finish(v, true);
    }

    void stopAll() {
        if (voices.isEmpty()) return;
        for (Voice v : new ArrayList<>(voices.values())) finish(v, false);
        changed();
    }

    /** Stops everything and leaves call mode at once (before recording from the microphone). */
    void stopAllNow() {
        stopAll();
        exitCommNow();
    }

    /** Applies new volume settings of a sound to its voice if it is playing. */
    void refresh(Sound s) {
        Voice v = voices.get(s.id);
        if (v == null) return;
        v.sound.volume = s.volume;
        applyVolume(v);
        if (v.started) applyBoost(v);
    }

    void release() {
        released = true;
        for (Voice v : new ArrayList<>(voices.values())) finish(v, false);
        exitCommNow();
        h.removeCallbacksAndMessages(null);
    }

    private void onPrepared(Voice v) {
        if (voices.get(v.sound.id) != v) return;
        v.duration = Math.max(0, v.mp.getDuration());
        if (v.end > 0 && v.duration > 0 && v.end > v.duration) v.end = 0;
        if (v.duration > 0 && v.start >= v.duration) v.start = 0;
        applyVolume(v);
        if (v.start > 0) v.mp.seekTo(v.start, MediaPlayer.SEEK_CLOSEST);
        long wait = micMode ? commSince + COMM_SETTLE_MS - SystemClock.uptimeMillis() : 0;
        if (wait > 0) {
            h.postDelayed(() -> begin(v), wait);
        } else {
            begin(v);
        }
    }

    private void begin(Voice v) {
        if (voices.get(v.sound.id) != v) return;
        try {
            applyBoost(v);
            v.mp.start();
            v.started = true;
        } catch (IllegalStateException e) {
            finish(v, true);
            cb.onPlaybackError(v.sound);
            return;
        }
        startTicker();
    }

    private void onCompleted(Voice v) {
        if (voices.get(v.sound.id) != v) return;
        if (v.manualLoop) {
            try {
                v.mp.seekTo(v.start, MediaPlayer.SEEK_CLOSEST);
                v.seekedAt = SystemClock.uptimeMillis();
                v.mp.start();
                return;
            } catch (IllegalStateException ignored) {
                // fall through and stop
            }
        }
        finish(v, true);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (voices.isEmpty() || released) {
                ticking = false;
                return;
            }
            long now = SystemClock.uptimeMillis();
            for (Voice v : new ArrayList<>(voices.values())) {
                if (!v.started) continue;
                // right after a loop seek the position can still read as the old one
                if (now - v.seekedAt < SEEK_GRACE_MS) continue;
                int pos;
                try {
                    pos = v.mp.getCurrentPosition();
                } catch (IllegalStateException e) {
                    continue;
                }
                if (v.end > 0 && pos >= v.end) {
                    if (v.sound.loop) {
                        try {
                            v.mp.seekTo(v.start, MediaPlayer.SEEK_CLOSEST);
                            v.seekedAt = now;
                        } catch (IllegalStateException e) {
                            finish(v, true);
                        }
                    } else {
                        finish(v, true);
                    }
                    continue;
                }
                int end = v.end > 0 ? v.end : v.duration;
                float f = end > v.start ? (pos - v.start) / (float) (end - v.start) : 0f;
                cb.onProgress(v.sound.id, clamp(f, 0f, 1f));
            }
            h.postDelayed(this, TICK_MS);
        }
    };

    private void startTicker() {
        if (ticking) return;
        ticking = true;
        h.postDelayed(tick, TICK_MS);
    }

    private void finish(Voice v, boolean notify) {
        if (voices.get(v.sound.id) == v) voices.remove(v.sound.id);
        if (v.boost != null) {
            try {
                v.boost.release();
            } catch (RuntimeException ignored) {
                // already gone
            }
            v.boost = null;
        }
        try {
            v.mp.release();
        } catch (RuntimeException ignored) {
            // already released
        }
        if (voices.isEmpty()) scheduleCommExit();
        if (notify) changed();
    }

    private void changed() {
        if (!released) cb.onPlaybackChanged();
    }

    private void applyVolume(Voice v) {
        float vol = clamp(master * Math.min(1f, v.sound.volume), 0f, 1f);
        try {
            v.mp.setVolume(vol, vol);
        } catch (IllegalStateException ignored) {
            // released meanwhile
        }
    }

    /** Extra loudness: global boost plus per-sound volume above 100 %. */
    private void applyBoost(Voice v) {
        double extra = v.sound.volume > 1f ? 20 * Math.log10(v.sound.volume) : 0;
        int gainMb = (int) Math.round((boostDb + extra) * 100);
        try {
            if (gainMb <= 0) {
                if (v.boost != null) v.boost.setEnabled(false);
                return;
            }
            if (v.boost == null) v.boost = new LoudnessEnhancer(v.mp.getAudioSessionId());
            v.boost.setTargetGain(gainMb);
            v.boost.setEnabled(true);
        } catch (RuntimeException e) {
            // the effect is not available on this device: play without boost
            if (v.boost != null) {
                try {
                    v.boost.release();
                } catch (RuntimeException ignored) {
                    // nothing to do
                }
                v.boost = null;
            }
        }
    }

    // ---- voice-call routing ----------------------------------------------------------------

    private final Runnable exitComm = this::exitCommNow;

    private void enterComm() {
        h.removeCallbacks(exitComm);
        if (commActive || am == null) return;
        try {
            am.setMode(AudioManager.MODE_IN_COMMUNICATION);
            commActive = true;
            commSince = SystemClock.uptimeMillis();
            routeToSpeaker();
        } catch (RuntimeException ignored) {
            // the system refused: sounds still play, just as normal audio
        }
        if (commActive && maxCallVolume) raiseCallVolume();
    }

    private void raiseCallVolume() {
        try {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL);
            int cur = am.getStreamVolume(AudioManager.STREAM_VOICE_CALL);
            if (savedCallVolume < 0) savedCallVolume = cur;
            if (cur < max) am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, max, 0);
        } catch (RuntimeException ignored) {
            // e.g. "do not disturb" blocks volume changes
        }
    }

    private void restoreCallVolume() {
        if (savedCallVolume < 0 || am == null) return;
        try {
            am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, savedCallVolume, 0);
        } catch (RuntimeException ignored) {
            // nothing to do
        }
        savedCallVolume = -1;
    }

    private void scheduleCommExit() {
        if (!commActive) return;
        h.removeCallbacks(exitComm);
        h.postDelayed(exitComm, COMM_HOLD_MS);
    }

    private void exitCommNow() {
        h.removeCallbacks(exitComm);
        if (!commActive || am == null) return;
        if (!voices.isEmpty() && micMode && !released) return;
        commActive = false;
        restoreCallVolume();
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                am.clearCommunicationDevice();
            } else {
                legacySpeaker(false);
            }
            am.setMode(AudioManager.MODE_NORMAL);
        } catch (RuntimeException ignored) {
            // nothing more we can do
        }
    }

    private void routeToSpeaker() {
        if (Build.VERSION.SDK_INT >= 31) {
            for (AudioDeviceInfo d : am.getAvailableCommunicationDevices()) {
                if (d.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                    try {
                        am.setCommunicationDevice(d);
                    } catch (RuntimeException ignored) {
                        // keep the default route
                    }
                    return;
                }
            }
        } else {
            legacySpeaker(true);
        }
    }

    @SuppressWarnings("deprecation")
    private void legacySpeaker(boolean on) {
        am.setSpeakerphoneOn(on);
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }
}
