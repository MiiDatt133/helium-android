package computer.helium.android;

import android.app.Application;
import android.os.Build;
import android.webkit.WebView;

public class HeliumApp extends Application {

    @Override
    protected void attachBaseContext(android.content.Context base) {
        // WebView derives the Accept-Language request header AND
        // navigator.language from the process locale, and it caches that when
        // the engine starts. onCreate() is already too late - this runs first.
        java.util.Locale.setDefault(java.util.Locale.US);
        if (android.os.Build.VERSION.SDK_INT >= 24) {
            android.os.LocaleList.setDefault(
                    android.os.LocaleList.forLanguageTags("en-US"));
        }
        super.attachBaseContext(base);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= 28) {
            WebView.setDataDirectorySuffix("helium");
        }
        // Loading ~98k hosts + 8.5k patterns is ~100ms of disk I/O. Doing it on
        // the main thread here delayed the first frame, which is why the browser
        // felt heavy despite having few features.
        new Thread(() -> AdBlocker.init(this), "adblock-init").start();
    }
}
