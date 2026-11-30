package computer.helium.android;

import android.app.Application;
import android.os.Build;
import android.webkit.WebView;

public class HeliumApp extends Application {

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
