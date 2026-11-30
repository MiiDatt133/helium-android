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

    public void destroy() {
        view.stopLoading();
        view.loadUrl("about:blank");
        view.removeAllViews();
        view.destroy();
    }
}
