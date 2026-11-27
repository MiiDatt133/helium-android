package computer.helium.android;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Filter engine fed by Helium's own uBlock Origin asset set
 * (imputnet/uBlock 1.77.0: easylist, easyprivacy, ublock filters,
 * helium/unbreak.txt, helium/annoyances.txt).
 *
 * Network rules only. Cosmetic rules cannot be enforced by the platform
 * WebView engine, so they are dropped at build time rather than silently
 * ignored at runtime.
 */
public final class AdBlocker {
    private static final String TAG = "HeliumAdBlock";

    private static final Set<String> HOSTS = new HashSet<>();
    private static final Set<String> ALLOW = new HashSet<>();
    private static final Map<String, List<String>> PATHS = new HashMap<>();

    private static boolean loaded;

    private AdBlocker() {
    }

    public static synchronized void init(Context ctx) {
        if (loaded) return;
        loaded = true;
        long t0 = System.currentTimeMillis();
        loadSet(ctx, "filters/hosts.txt", HOSTS);
        loadSet(ctx, "filters/allow.txt", ALLOW);
        loadPaths(ctx, "filters/patterns.txt");
        Log.i(TAG, "filters: " + HOSTS.size() + " hosts, " + ALLOW.size()
                + " allow, " + PATHS.size() + " path suffixes, "
                + (System.currentTimeMillis() - t0) + "ms");
    }

    private static void loadSet(Context ctx, String asset, Set<String> out) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                ctx.getAssets().open(asset), "UTF-8"))) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (!line.isEmpty() && !line.startsWith("!") && !line.startsWith("#")) {
                    out.add(line.toLowerCase(Locale.US));
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "unable to load " + asset, e);
        }
    }

    private static void loadPaths(Context ctx, String asset) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                ctx.getAssets().open(asset), "UTF-8"))) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("!") || line.startsWith("#")) continue;
                int s = line.indexOf('/');
                if (s <= 0) continue;
                String key = line.substring(0, s).toLowerCase(Locale.US);
                String path = line.substring(s);
                List<String> bucket = PATHS.get(key);
                if (bucket == null) {
                    bucket = new ArrayList<>(2);
                    PATHS.put(key, bucket);
                }
                bucket.add(path);
            }
        } catch (Exception e) {
            Log.w(TAG, "unable to load " + asset, e);
        }
    }

    public static boolean isBlocked(Context ctx, String url) {
        if (!Prefs.adblock(ctx) || url == null) return false;
        if (!url.startsWith("http")) return false;
        init(ctx);
        String host = UrlUtils.host(url).toLowerCase(Locale.US);
        if (host.isEmpty()) return false;
        if (allowed(host)) return false;
        if (hostBlocked(host)) return true;
        return pathBlocked(host, url.toLowerCase(Locale.US));
    }

    private static boolean allowed(String host) {
        if (ALLOW.isEmpty()) return false;
        String h = host;
        while (true) {
            if (ALLOW.contains(h)) return true;
            int idx = h.indexOf('.');
            if (idx < 0 || idx >= h.length() - 1) return false;
            h = h.substring(idx + 1);
        }
    }

    private static boolean hostBlocked(String host) {
        String h = host;
        while (true) {
            // A bare TLD ("com", "top", "icu") in the list would block the whole
            // internet, so only match entries that contain a dot.
            if (h.indexOf('.') > 0 && HOSTS.contains(h)) return true;
            int idx = h.indexOf('.');
            if (idx < 0 || idx >= h.length() - 1) return false;
            h = h.substring(idx + 1);
        }
    }

    private static boolean pathBlocked(String host, String url) {
        if (PATHS.isEmpty()) return false;
        int slash = url.indexOf('/', url.indexOf("//") + 2);
        String path = slash < 0 ? "/" : url.substring(slash);
        String h = host;
        while (true) {
            List<String> bucket = PATHS.get(h);
            if (bucket != null) {
                for (int i = 0; i < bucket.size(); i++) {
                    if (path.startsWith(bucket.get(i))) return true;
                }
            }
            int idx = h.indexOf('.');
            if (idx < 0 || idx >= h.length() - 1) return false;
            h = h.substring(idx + 1);
        }
    }

    public static int size() {
        return HOSTS.size();
    }

    public static int allowSize() {
        return ALLOW.size();
    }

    public static int patternSize() {
        return PATHS.size();
    }
}
