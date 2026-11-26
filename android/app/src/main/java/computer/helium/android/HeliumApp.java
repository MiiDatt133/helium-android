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
        AdBlocker.init(this);
    }
}
