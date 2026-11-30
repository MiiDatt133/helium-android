package computer.helium.android;

import android.content.Context;
import android.webkit.WebView;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Collections;

/**
 * Injects fp.js at document-start so it runs before any page script can read
 * canvas / WebGL / audio / navigator values. WebView cannot do this through
 * loadUrl or an injected <script> tag (CSP blocks it and it would run too late),
 * so androidx.webkit's addDocumentStartJavaScript is the only reliable hook.
 */
final class Fingerprint {

    private static String script;

    private Fingerprint() {}

    /** True when the WebView build supports document-start injection. */
    static boolean supported() {
        return WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT);
    }

    /** Reads fp.js once and caches it. */
    private static synchronized String script(Context ctx) {
        if (script != null) return script;
        try (InputStream in = ctx.getAssets().open("fp.js")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            script = out.toString("UTF-8");
        } catch (Exception e) {
            script = "";
        }
        return script;
    }

    /**
     * Installs the hardening script on a fresh WebView. Safe to call on every
     * tab; failures are swallowed because fingerprint protection is best-effort
     * and must never break page loading.
     */
    static void install(Context ctx, WebView view) {
        if (!Prefs.bool(ctx, Prefs.FP_SHIELD, true)) return;
        if (!supported()) return;
        String js = script(ctx);
        if (js.isEmpty()) return;
        // fp.js checks this flag to honour the Settings toggles.
        String prefix = "window.__heliumTzShield="
                + Prefs.bool(ctx, Prefs.FP_TIMEZONE, true) + ";\n";
        try {
            WebViewCompat.addDocumentStartJavaScript(
                    view, prefix + js, Collections.singleton("*"));
        } catch (Exception ignored) {
        }
    }
}