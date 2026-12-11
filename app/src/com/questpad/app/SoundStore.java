package com.questpad.app;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * The sound library. Audio files are copied into the app's private storage, so a sound keeps
 * working when the original file is moved or deleted, and after a reboot.
 */
final class SoundStore {
    private static final long MAX_BYTES = 300L * 1024 * 1024;
    private static final String KEY = "sounds";

    final File dir;
    final List<Sound> sounds = new ArrayList<>();
    private final SharedPreferences prefs;

    SoundStore(Context c, SharedPreferences prefs) {
        this.prefs = prefs;
        dir = new File(c.getFilesDir(), "sounds");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        load();
    }

    private void load() {
        sounds.clear();
        String raw = prefs.getString(KEY, "[]");
        try {
            JSONArray a = new JSONArray(raw);
            Set<String> ids = new HashSet<>();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                Sound s = Sound.fromJson(o);
                if (s.file.isEmpty() || s.file.contains("/")) continue;
                if (s.id.isEmpty() || !ids.add(s.id)) {
                    s.id = UUID.randomUUID().toString();
                    ids.add(s.id);
                }
                sounds.add(s);
            }
            // An empty list next to audio files means the list was lost: bring the sounds back.
            if (sounds.isEmpty()) recoverFromFiles();
        } catch (Exception e) {
            // Saved list is damaged: rebuild it from the audio files so nothing is lost.
            sounds.clear();
            recoverFromFiles();
        }
    }

    private void recoverFromFiles() {
        File[] files = dir.listFiles();
        if (files == null) return;
        java.util.Arrays.sort(files, (x, y) -> Long.compare(x.lastModified(), y.lastModified()));
        int n = 1;
        for (File f : files) {
            if (!f.isFile() || f.length() == 0) continue;
            Sound s = newSound("Звук " + n, f, 0);
            s.color = n - 1;
            n++;
            sounds.add(s);
        }
    }

    void save() {
        try {
            JSONArray a = new JSONArray();
            for (Sound s : sounds) a.put(s.toJson());
            prefs.edit().putString(KEY, a.toString()).apply();
        } catch (Exception ignored) {
            // JSON of plain values cannot fail in practice
        }
    }

    File file(Sound s) {
        return new File(dir, s.file);
    }

    /** Marks sounds whose audio file is gone. */
    void refreshMissing() {
        for (Sound s : sounds) s.missing = !file(s).isFile();
    }

    Sound byId(String id) {
        for (Sound s : sounds) if (s.id.equals(id)) return s;
        return null;
    }

    void add(Sound s) {
        sounds.add(s);
    }

    void remove(Sound s) {
        sounds.remove(s);
        //noinspection ResultOfMethodCallIgnored
        file(s).delete();
    }

    boolean move(Sound s, int delta) {
        int i = sounds.indexOf(s);
        int j = i + delta;
        if (i < 0 || j < 0 || j >= sounds.size()) return false;
        sounds.remove(i);
        sounds.add(j, s);
        return true;
    }

    int nextColor() {
        return sounds.size() % Ui.PALETTE.length;
    }

    String nextEmoji() {
        return Ui.DEFAULT_EMOJI[sounds.size() % Ui.DEFAULT_EMOJI.length];
    }

    String nextRecordingName() {
        int n = 1;
        while (true) {
            String name = "Запись " + n;
            boolean used = false;
            for (Sound s : sounds) {
                if (s.name.equalsIgnoreCase(name)) {
                    used = true;
                    break;
                }
            }
            if (!used) return name;
            n++;
        }
    }

    File newRecordingFile() {
        return new File(dir, "rec-" + UUID.randomUUID() + ".m4a");
    }

    /**
     * Deletes files no sound refers to (left over from an interrupted import or recording).
     * Never runs on an empty list, so a lost list can not wipe the audio files.
     */
    void deleteOrphans() {
        if (sounds.isEmpty()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        Set<String> used = new HashSet<>();
        for (Sound s : sounds) used.add(s.file);
        for (File f : files) {
            //noinspection ResultOfMethodCallIgnored
            if (!used.contains(f.getName())) f.delete();
        }
    }

    static Sound newSound(String name, File f, int durationMs) {
        Sound s = new Sound();
        s.id = UUID.randomUUID().toString();
        s.name = name;
        s.file = f.getName();
        s.durationMs = Math.max(0, durationMs);
        s.added = System.currentTimeMillis();
        return s;
    }

    // ---- import (runs on a background thread) ---------------------------------------------

    /** An import problem with a message that can be shown to the user. */
    static final class ImportException extends IOException {
        private static final long serialVersionUID = 1L;

        ImportException(String message) {
            super(message);
        }
    }

    static Sound importUri(Context c, File dir, Uri uri, String nameOverride) throws IOException {
        ContentResolver cr = c.getContentResolver();
        String display = null;
        try (Cursor cur = cr.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int i = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) display = cur.getString(i);
            }
        } catch (Exception ignored) {
            // some providers do not support queries
        }
        if (display == null || display.trim().isEmpty()) display = uri.getLastPathSegment();
        if (display == null || display.trim().isEmpty()) display = "Звук";

        int dot = display.lastIndexOf('.');
        String ext = dot > 0 && dot < display.length() - 1
                ? display.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
        if (!ext.matches("[a-z0-9]{1,5}")) {
            String mime = cr.getType(uri);
            String fromMime = mime == null ? null : MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
            ext = fromMime != null && fromMime.matches("[a-z0-9]{1,5}") ? fromMime : "audio";
        }
        String base = dot > 0 ? display.substring(0, dot) : display;

        File out = new File(dir, UUID.randomUUID() + "." + ext);
        long total = 0;
        try (InputStream in = cr.openInputStream(uri); OutputStream os = new FileOutputStream(out)) {
            if (in == null) throw new ImportException("не удалось открыть файл");
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                os.write(buf, 0, n);
                total += n;
                if (total > MAX_BYTES) throw new ImportException("файл больше 300 МБ");
            }
        } catch (IOException | RuntimeException e) {
            //noinspection ResultOfMethodCallIgnored
            out.delete();
            throw e;
        }
        int duration = total == 0 ? -1 : probeDuration(out);
        if (duration < 0) {
            //noinspection ResultOfMethodCallIgnored
            out.delete();
            throw new ImportException("это не аудиофайл");
        }
        String name = nameOverride != null && !nameOverride.trim().isEmpty() ? nameOverride : cleanName(base);
        return newSound(name, out, duration);
    }

    static String cleanName(String raw) {
        String s = raw.replace('_', ' ').replaceAll("\\s+", " ").trim();
        if (s.isEmpty()) s = "Звук";
        if (s.length() > 40) s = s.substring(0, 40).trim();
        return s;
    }

    /** Duration in ms, 0 if unknown, -1 if the file has no playable audio. */
    static int probeDuration(File f) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getAbsolutePath());
            String hasVideo = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO);
            String hasAudio = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO);
            if (hasVideo != null && hasAudio == null) return -1; // a video without sound
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (d == null) return probeWithPlayer(f);
            return (int) Math.max(0, Math.min(Integer.MAX_VALUE, Long.parseLong(d.trim())));
        } catch (Exception e) {
            return probeWithPlayer(f);
        } finally {
            try {
                r.release();
            } catch (Exception ignored) {
                // nothing to do
            }
        }
    }

    private static int probeWithPlayer(File f) {
        MediaPlayer mp = new MediaPlayer();
        try {
            mp.setDataSource(f.getAbsolutePath());
            mp.prepare();
            return Math.max(0, mp.getDuration());
        } catch (Exception e) {
            return -1;
        } finally {
            mp.release();
        }
    }
}
