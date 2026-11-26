package computer.helium.android;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Host-based ad/tracker blocking. Blocklist ships in assets, never fetched at runtime. */
public final class AdBlocker {
    private static final String TAG = "HeliumAdBlock";
    private static final Set<String> HOSTS = new HashSet<>();
    private static boolean loaded;

    private AdBlocker() {
    }

    public static synchronized void init(Context ctx) {
        if (loaded) return;
        loaded = true;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                ctx.getAssets().open("blocklist.txt"), "UTF-8"))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String host = line.trim().toLowerCase(Locale.US);
                if (host.isEmpty() || host.startsWith("#") || host.startsWith("!")) continue;
                HOSTS.add(host);
            }
        } catch (Exception e) {
            Log.w(TAG, "unable to load blocklist", e);
        }
        Log.i(TAG, "blocklist entries: " + HOSTS.size());
    }

    public static boolean isBlocked(Context ctx, String url) {
        if (!Prefs.adblock(ctx) || url == null) return false;
        if (!url.startsWith("http")) return false;
        init(ctx);
        String host = UrlUtils.host(url);
        if (host.isEmpty()) return false;
        if (HOSTS.contains(host)) return true;
        int idx = host.indexOf('.');
        while (idx > 0 && idx < host.length() - 1) {
            String parent = host.substring(idx + 1);
            if (HOSTS.contains(parent)) return true;
            idx = host.indexOf('.', idx + 1);
        }
        return false;
    }

    public static boolean shouldBlock(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.US);
        if (HOSTS.contains(h)) return true;
        int idx = h.indexOf('.');
        while (idx > 0 && idx < h.length() - 1) {
            String parent = h.substring(idx + 1);
            if (HOSTS.contains(parent)) return true;
            idx = h.indexOf('.', idx + 1);
        }
        return false;
    }

    public static int size() {
        return HOSTS.size();
    }
}
