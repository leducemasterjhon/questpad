package com.questpad.app;

import org.json.JSONException;
import org.json.JSONObject;

/** One pad: an audio file stored inside the app plus how to play it. */
final class Sound {
    String id = "";
    String name = "Звук";
    /** File name inside the app's private "sounds" folder. */
    String file = "";
    String emoji = "🔊";
    int color;
    /** 0..2; above 1 the sound is boosted with a loudness effect. */
    float volume = 1f;
    boolean loop;
    boolean fav;
    /** Trim: start offset and end offset in ms, endMs == 0 means "until the end". */
    int startMs;
    int endMs;
    int durationMs;
    long added;

    /** Not saved: true when the audio file is gone. */
    boolean missing;

    /** Length that is actually played, after trimming. */
    int playLengthMs() {
        if (durationMs <= 0) return 0;
        int end = endMs > 0 ? Math.min(endMs, durationMs) : durationMs;
        return Math.max(0, end - Math.max(0, startMs));
    }

    Sound copy() {
        Sound s = new Sound();
        s.id = id;
        s.apply(this);
        s.file = file;
        s.durationMs = durationMs;
        s.added = added;
        s.missing = missing;
        return s;
    }

    /** Copies the user-editable settings from another sound. */
    void apply(Sound o) {
        name = o.name;
        emoji = o.emoji;
        color = o.color;
        volume = o.volume;
        loop = o.loop;
        fav = o.fav;
        startMs = o.startMs;
        endMs = o.endMs;
    }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("n", name);
        o.put("f", file);
        o.put("e", emoji);
        o.put("c", color);
        o.put("v", (double) volume);
        o.put("l", loop);
        o.put("fav", fav);
        o.put("s", startMs);
        o.put("t", endMs);
        o.put("d", durationMs);
        o.put("a", added);
        return o;
    }

    static Sound fromJson(JSONObject o) {
        Sound s = new Sound();
        s.id = o.optString("id", "");
        s.name = o.optString("n", "Звук");
        s.file = o.optString("f", "");
        s.emoji = o.optString("e", "🔊");
        s.color = o.optInt("c", 0);
        s.volume = (float) Math.max(0, Math.min(2, o.optDouble("v", 1)));
        s.loop = o.optBoolean("l", false);
        s.fav = o.optBoolean("fav", false);
        s.startMs = Math.max(0, o.optInt("s", 0));
        s.endMs = Math.max(0, o.optInt("t", 0));
        s.durationMs = Math.max(0, o.optInt("d", 0));
        s.added = o.optLong("a", 0);
        if (s.name.trim().isEmpty()) s.name = "Звук";
        if (s.emoji.isEmpty()) s.emoji = "🔊";
        return s;
    }
}
