package com.sow.app;

import java.net.HttpURLConnection;
import java.net.URL;

/** Checks whether .com sites open. Returns 2 = green, 1 = yellow, 0 = red. */
final class Probe {
    private Probe() {}
    static final String[] SITES = {
            "https://www.google.com/generate_204",
            "https://www.youtube.com/",
            "https://www.cloudflare.com/cdn-cgi/trace",
    };
    static final int SLOW_MS = 1500;

    static int check() {
        int ok = 0;
        long total = 0;
        for (String s : SITES) {
            long t0 = System.currentTimeMillis();
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(s).openConnection();
                c.setConnectTimeout(6000);
                c.setReadTimeout(6000);
                c.setInstanceFollowRedirects(true);
                c.setUseCaches(false);
                c.setRequestProperty("User-Agent", "StreetOpenWorld/1.0");
                int code = c.getResponseCode();
                c.getInputStream().read(new byte[512]);
                if (code >= 200 && code < 400) {
                    ok++;
                    total += System.currentTimeMillis() - t0;
                }
            } catch (Exception ignored) {
                // site did not open
            } finally {
                if (c != null) c.disconnect();
            }
        }
        if (ok == 0) return 0;
        if (ok < SITES.length) return 1;
        return total / ok > SLOW_MS ? 1 : 2;
    }
}
