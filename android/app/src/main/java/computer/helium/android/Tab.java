package computer.helium.android;

import android.annotation.SuppressLint;
import android.content.Context;
import android.webkit.CookieManager;
import android.view.View;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;

/** One browsing context. Incognito tabs never touch history or persistent cookies. */
public class Tab {

    public interface Listener {
        void onTitle(Tab tab, String title);

        void onUrl(Tab tab, String url);

        void onProgress(Tab tab, int progress);

        void onFullscreen(Tab tab, View view, WebChromeClient.CustomViewCallback callback);

        void onExitFullscreen(Tab tab);

        void onFinished(Tab tab, String url);

        void onNewWindow(Tab tab, String url, boolean incognito);
    }

    private final Context ctx;
    private final boolean incognito;
    private final WebView view;
    private Listener listener;
    private String title = "";
    private String url = "";
    private boolean loading;
    private boolean needsLoad;

    @SuppressLint("SetJavaScriptEnabled")
    public Tab(Context ctx, boolean incognito) {
        this.ctx = ctx;
        this.incognito = incognito;
        this.view = new WebView(ctx);
        configure();
    }

    private void configure() {
        Fingerprint.install(ctx, view);
        WebSettings s = view.getSettings();
        s.setJavaScriptEnabled(Prefs.js(ctx));
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(!incognito);
        s.setBlockNetworkImage(!Prefs.images(ctx));
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setGeolocationEnabled(false);
        s.setSaveFormData(!incognito);
        if (incognito) {
            s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        }
        s.setUserAgentString(userAgent());

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(!incognito);
        cm.setAcceptThirdPartyCookies(view, !incognito && !Prefs.blockThirdParty(ctx));

        int bg = ctx.getResources().getColor(
                ctx.getResources().getIdentifier("helium_bg", "color", ctx.getPackageName()),
                ctx.getTheme());
        view.setBackgroundColor(bg);

        view.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                String u = req.getUrl().toString();
                String scheme = req.getUrl().getScheme();
                if (scheme != null && !scheme.equals("http") && !scheme.equals("https")
                        && !scheme.equals("file") && !scheme.equals("about")
                        && !scheme.equals("data")) {
                    try {
                        ctx.startActivity(new android.content.Intent(
                                android.content.Intent.ACTION_VIEW, req.getUrl()));
                    } catch (Exception ignored) {
                    }
                    return true;
                }
                return false;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
                if (AdBlocker.isBlocked(ctx, req.getUrl().toString())) {
                    return new WebResourceResponse("text/plain", "utf-8",
                            new ByteArrayInputStream(new byte[0]));
                }
                return null;
            }

            @Override
            public void onPageStarted(WebView v, String u, android.graphics.Bitmap favicon) {
                loading = true;
                // Leaving reader view by tapping a link or typing a URL must drop
                // the flag, otherwise the new page is still treated as reader.
                if (reader && readerUrl != null && !readerUrl.equals(u)
                        && !"about:blank".equals(u)) {
                    reader = false;
                    readerUrl = null;
                }
                injectCosmeticCss();
                url = u;
                if (listener != null) listener.onUrl(Tab.this, u);
            }

            @Override
            public void onPageFinished(WebView v, String u) {
                loading = false;
                url = u;
                if (listener != null) listener.onFinished(Tab.this, u);
            }
        });

        view.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView v, int p) {
                if (listener != null) listener.onProgress(Tab.this, p);
            }

            @Override
            public void onReceivedTitle(WebView v, String t) {
                title = t == null ? "" : t;
                if (listener != null) listener.onTitle(Tab.this, title);
            }

            @Override
            public void onShowCustomView(View v, CustomViewCallback cb) {
                if (listener != null) listener.onFullscreen(Tab.this, v, cb);
            }

            @Override
            public void onHideCustomView() {
                if (listener != null) listener.onExitFullscreen(Tab.this);
            }
        });
    }

    private String userAgent() {
        if (Prefs.desktop(ctx)) {
            return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko)"
                    + " Chrome/126.0.0.0 Safari/537.36";
        }
        // WebView's stock UA carries "Version/4.0" and "; wv)", which GitHub and
        // other sites classify as a bot / embedded browser. Emit a plain Chrome
        // on Android UA built from the real Chrome major version of the engine.
        String stock = WebSettings.getDefaultUserAgent(ctx);
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("Chrome/(\\d+)").matcher(stock);
        String major = m.find() ? m.group(1) : "126";
        // Chrome's User-Agent Reduction froze the Android token to "10; K" in
        // Chrome 110. Reporting the real OS version here made the UA unique
        // (and leaked the device), so match what every other Chrome sends.
        return "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko)"
                + " Chrome/" + major + ".0.0.0 Mobile Safari/537.36";
    }


    /** Re-apply settings changed in the settings screen. */
    public void applyPrefs() {
        WebSettings s = view.getSettings();
        s.setJavaScriptEnabled(Prefs.js(ctx));
        s.setBlockNetworkImage(!Prefs.images(ctx));
        s.setUserAgentString(userAgent());
        CookieManager.getInstance().setAcceptThirdPartyCookies(view,
                !incognito && !Prefs.blockThirdParty(ctx));
    }

    boolean hasUrl() { return url != null && !url.isEmpty(); }

    boolean needsLoad() { return needsLoad; }

    void setUrl(String u) {
        this.url = u == null ? "" : u;
        this.needsLoad = true;
    }

    private void injectCosmeticCss() {
        if (!Prefs.adblock(ctx)) return;
        String css = AdBlocker.cosmeticCss(ctx, url);
        if (css == null) return;
        // Element hiding has to run as CSS: WebView cannot remove DOM nodes
        // before the page scripts run, and doing it later makes the layout jump.
        String js = "(function(){var s=document.createElement('style');"
                + "s.textContent=" + jsQuote(css) + ";"
                + "(document.head||document.documentElement).appendChild(s);})();";
        view.evaluateJavascript(js, null);
    }

    private static String jsQuote(String v) {
        StringBuilder sb = new StringBuilder("'");
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c == '\\' || c == '\'') sb.append('\\');
            sb.append(c);
        }
        return sb.append('\'').toString();
    }

    public void load(String u) {
        needsLoad = false;
        if (UrlUtils.isHome(u)) {
            url = UrlUtils.HOME;
            view.loadUrl("about:blank");
            if (listener != null) listener.onUrl(this, url);
            return;
        }
        url = u;
        // WebView builds Accept-Language from the system LocaleList and offers no
        // API to override it, so the header is pinned here for the top-level
        // navigation. The app's Resources locale (en-US) does not reach it.
        java.util.Map<String, String> headers = new java.util.HashMap<>();
        headers.put("Accept-Language", "en-US,en;q=0.9");
        view.loadUrl(UrlUtils.upgrade(u, Prefs.httpsOnly(ctx)), headers);
        if (listener != null) listener.onUrl(this, url);
    }

    public void reload() {
        // view.reload() reissues the request without the headers passed to
        // loadUrl(), which silently dropped the pinned Accept-Language.
        if (url != null && !url.isEmpty()) load(url);
        else view.reload();
    }

    public void stop() {
        view.stopLoading();
    }

    public boolean isLoading() {
        return view.getProgress() < 100;
    }

    public void goBack() {
        view.goBack();
    }

    public void goForward() {
        view.goForward();
    }

    public boolean canGoBack() {
        return view.canGoBack();
    }

    public boolean canGoForward() {
        return view.canGoForward();
    }

    public WebView web() {
        return view;
    }

    public String title() {
        return title;
    }

    public String url() {
        return url;
    }

    public boolean incognito() {
        return incognito;
    }

    public void setListener(Listener l) {
        this.listener = l;
    }


    // ---- reader mode ----
    private String readerUrl;
    private boolean reader;

    boolean isReader() { return reader; }

    /**
     * Re-renders the page as plain article text. Extraction runs in the page,
     * then the result is loaded back through loadDataWithBaseURL so relative
     * links keep working. The original URL is kept so exit can restore it.
     */
    void enterReader() {
        if (reader || view == null) return;
        String js = "(function(){"
            + "var best=null,bestScore=0;"
            + "var cands=document.querySelectorAll('article,main,[role=main],div,section');"
            + "for(var i=0;i<cands.length;i++){"
            + "  var e=cands[i];"
            + "  var p=e.querySelectorAll('p');"
            + "  var score=0;"
            + "  for(var j=0;j<p.length;j++){score+=p[j].innerText.trim().length;}"
            + "  score=score/(1+e.querySelectorAll('a').length*0.3);"
            + "  if(score>bestScore){bestScore=score;best=e;}"
            + "}"
            + "if(!best||bestScore<200)return '';"
            + "var h=document.createElement('div');"
            + "h.setAttribute('style','max-width:38em;margin:0 auto;padding:24px 18px;'"
            + "+'font:18px/1.65 Georgia,serif;color:#1a1a1a;background:#fdfdfb;');"
            + "h.innerHTML='<h1 style=\"font-size:1.6em;line-height:1.25;\">'"
            + "+document.title.replace(/[<>&]/g,'')+'</h1>'+best.innerHTML;"
            + "return h.outerHTML;"
            + "})()";
        reader = true;
        readerUrl = url;
        view.evaluateJavascript(js, value -> {
            if (!reader || view == null) return;
            String html = unquoteJson(value);
            if (html == null || html.isEmpty()) {
                reader = false;
                android.widget.Toast.makeText(ctx, R.string.reader_failed,
                        android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            view.loadDataWithBaseURL(url,
                    "<!DOCTYPE html><html><head><meta name=\"viewport\" "
                    + "content=\"width=device-width,initial-scale=1\"></head><body "
                    + "style=\"margin:0;background:#fdfdfb\">" + html + "</body></html>",
                    "text/html", "utf-8", url);
        });
    }

    void exitReader() {
        reader = false;
        if (readerUrl != null) load(readerUrl);
        readerUrl = null;
    }

    /** evaluateJavascript returns a JSON string literal; decode it without a JSON lib. */
    private static String unquoteJson(String v) {
        if (v == null || v.length() < 2 || v.charAt(0) != '"') return null;
        String body = v.substring(1, v.length() - 1);
        StringBuilder sb = new StringBuilder(body.length());
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (c == '\\' && i + 1 < body.length()) {
                char n = body.charAt(++i);
                if (n == 'n') sb.append('\n');
                else if (n == 't') sb.append('\t');
                else if (n == 'r') sb.append('\r');
                else if (n == 'u' && i + 4 < body.length()) {
                    sb.append((char) Integer.parseInt(body.substring(i + 1, i + 5), 16));
                    i += 4;
                } else sb.append(n);
            } else sb.append(c);
        }
        return sb.toString();
    }

    public void destroy() {
        view.stopLoading();
        view.loadUrl("about:blank");
        view.removeAllViews();
        view.destroy();
    }
}
