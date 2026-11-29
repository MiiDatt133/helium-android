package computer.helium.android;

import android.content.Context;
import android.net.Uri;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/** URL parsing/search heuristics shared by the omnibox and tabs. */
public final class UrlUtils {
    public static final String HOME = "about:blank";

    private UrlUtils() {
    }

    /** Turns omnibox text into a loadable URL, searching when it is not one. */
    public static String normalize(Context ctx, String input) {
        String s = input == null ? "" : input.trim();
        if (s.isEmpty()) return HOME;
        if (s.startsWith("about:") || s.startsWith("data:") || s.startsWith("file:")) return s;

        Uri parsed = Uri.parse(s);
        if (parsed.getScheme() != null && parsed.getAuthority() != null) return s;

        boolean looksLikeHost = !s.contains(" ")
                && (s.contains(".") || s.startsWith("localhost") || s.contains(":"));

        if (looksLikeHost) return "https://" + s;

        return searchUrl(ctx, s);
    }

    public static String searchUrl(Context ctx, String query) {
        String engine = Prefs.str(ctx, "search_engine", "duckduckgo");
        String encoded = query;
        try {
            encoded = URLEncoder.encode(query, "UTF-8");
        } catch (UnsupportedEncodingException ignored) {
            // UTF-8 is always available.
        }
        switch (engine) {
            case "google":
                return "https://www.google.com/search?q=" + encoded;
            case "startpage":
                return "https://www.startpage.com/sp/search?query=" + encoded;
            case "brave":
                return "https://search.brave.com/search?q=" + encoded;
            case "custom": {
                String tpl = Prefs.str(ctx, "search_custom_url", "");
                if (tpl.contains("%s")) return tpl.replace("%s", encoded);
                return "https://duckduckgo.com/?q=" + encoded;
            }
            default:
                return "https://duckduckgo.com/?q=" + encoded;
        }
    }

    /** Upgrades http:// to https:// when HTTPS-only is enabled. */
    public static String upgrade(String url, boolean httpsOnly) {
        if (!httpsOnly || url == null) return url;
        if (url.startsWith("http://")) return "https://" + url.substring("http://".length());
        return url;
    }

    /** Short label for the omnibox and tab strip. */
    public static boolean isHome(String url) {
        return url == null || url.isEmpty() || HOME.equals(url);
    }

    public static String pretty(String url) {
        if (url == null || url.isEmpty()) return "";
        if (url.equals(HOME)) return "";
        Uri u = Uri.parse(url);
        String host = u.getHost();
        if (host == null) return url;
        if (host.startsWith("www.")) host = host.substring(4);
        String path = u.getEncodedPath();
        if (path == null) path = "";
        if (path.equals("/")) path = "";
        String query = u.getEncodedQuery();
        return host + path + (query == null ? "" : "?" + query);
    }

    public static String host(String url) {
        Uri u = Uri.parse(url);
        String h = u.getHost();
        return h == null ? "" : h.toLowerCase(java.util.Locale.US);
    }

    public static boolean isHttps(String url) {
        return url != null && url.startsWith("https://");
    }
}
