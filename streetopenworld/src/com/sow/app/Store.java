package com.sow.app;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Measurements: one line "lat,lon,level,time" each. */
final class Store {
    private Store() {}

    static final class Zone {
        double lat, lon; // south-west corner
        int sum, n;

        int level() {
            float avg = sum / (float) n;
            return avg >= 1.5f ? 2 : avg >= 0.75f ? 1 : 0;
        }
    }

    private static File file(Context c) { return new File(c.getFilesDir(), "points.csv"); }

    static synchronized void add(Context c, double lat, double lon, int level) {
        try (FileWriter w = new FileWriter(file(c), true)) {
            w.write(String.format(Locale.ROOT, "%.6f,%.6f,%d,%d%n", lat, lon, level, System.currentTimeMillis()));
        } catch (Exception ignored) {
            // disk full: skip this point
        }
    }

    static synchronized List<Zone> zones(Context c) {
        Map<Long, Zone> map = new HashMap<>();
        File f = file(c);
        if (f.isFile()) {
            try (BufferedReader r = new BufferedReader(new FileReader(f))) {
                String line;
                while ((line = r.readLine()) != null) {
                    String[] p = line.split(",");
                    if (p.length < 3) continue;
                    try {
                        double lat = Double.parseDouble(p[0]), lon = Double.parseDouble(p[1]);
                        int lv = Integer.parseInt(p[2]);
                        long k = Geo.cellKey(lat, lon);
                        Zone z = map.get(k);
                        if (z == null) {
                            z = new Zone();
                            z.lat = Math.floor(lat / Geo.CELL) * Geo.CELL;
                            z.lon = Math.floor(lon / Geo.CELL) * Geo.CELL;
                            map.put(k, z);
                        }
                        z.sum += Math.max(0, Math.min(2, lv));
                        z.n++;
                    } catch (NumberFormatException ignored) {
                        // damaged line
                    }
                }
            } catch (Exception ignored) {
                // unreadable: show what we have
            }
        }
        return new ArrayList<>(map.values());
    }

    static synchronized void clear(Context c) {
        //noinspection ResultOfMethodCallIgnored
        file(c).delete();
    }
}
