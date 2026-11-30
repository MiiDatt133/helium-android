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

    // Cosmetic rules: selector -> set of domains it applies to. An empty set
    // means "every site". Injected as one stylesheet per page.
    private static final Map<String, java.util.Set<String>> COSMETIC = new HashMap<>();

    private static volatile boolean loaded;

    private AdBlocker() {
    }

    private static volatile boolean initStarted;

    private static void initAsync(Context ctx) {
        if (initStarted) return;
        synchronized (AdBlocker.class) {
            if (initStarted) return;
            initStarted = true;
        }
        new Thread(() -> init(ctx.getApplicationContext()), "adblock-init").start();
    }

    public static synchronized void init(Context ctx) {
        if (loaded) return;
        loaded = true;
        long t0 = System.currentTimeMillis();
        loadSet(ctx, "filters/hosts.txt", HOSTS);
        loadSet(ctx, "filters/allow.txt", ALLOW);
        loadCosmetic(ctx);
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
        // Never make a WebView request wait for the background parse: on a cold
        // start the filter set is still loading and the lock would serialise
        // every subresource behind ~2.3 MB of parsing.
        if (!loaded) {
            initAsync(ctx);
            return false;
        }
        if (!Prefs.adblock(ctx) || url == null) return false;
        if (!url.startsWith("http")) return false;
        // loaded is volatile: reading it here keeps the common path lock-free.
        // Calling the synchronized init() on every subresource serialised all
        // WebView network threads on one monitor.
        if (!loaded) {
            initAsync(ctx);
            return false;
        }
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

    private static void loadCosmetic(Context ctx) {
        try (java.io.BufferedReader r = new java.io.BufferedReader(
                new java.io.InputStreamReader(ctx.getAssets().open("filters/cosmetic.txt")))) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("!")) continue;
                int sep = line.indexOf("##");
                if (sep < 0) continue;
                String domain = line.substring(0, sep).trim().toLowerCase();
                String selector = line.substring(sep + 2).trim();
                if (selector.isEmpty()) continue;
                java.util.Set<String> domains = COSMETIC.get(selector);
                if (domains == null) {
                    domains = new java.util.HashSet<>();
                    COSMETIC.put(selector, domains);
                }
                if (!domain.isEmpty()) domains.add(domain);
            }
        } catch (Exception e) {
            // A missing cosmetic list is not fatal: network blocking still works.
        }
    }

    /** Returns the CSS for a page, or null when there is nothing to hide. */
    public static String cosmeticCss(Context ctx, String host) {
        if (!loaded || COSMETIC.isEmpty() || host == null) return null;
        String h = host.toLowerCase();
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, java.util.Set<String>> e : COSMETIC.entrySet()) {
            java.util.Set<String> domains = e.getValue();
            if (domains.isEmpty()) {
                sb.append(e.getKey()).append(',');
            } else {
                for (String d : domains) {
                    if (h.equals(d) || h.endsWith("." + d)) {
                        sb.append(e.getKey()).append(',');
                        break;
                    }
                }
            }
        }
        if (sb.length() == 0) return null;
        sb.setLength(sb.length() - 1);
        // display:none rather than removing nodes: scripts that expect the
        // element to exist keep working, and layout does not jump.
        return sb + "{display:none !important}";
    }

}
