package computer.helium.android;

import android.content.Context;
import android.content.SharedPreferences;

/** Tiny typed wrapper over SharedPreferences. All state stays on-device. */
public final class Prefs {
    public static final String ADBLOCK = "adblock";
    public static final String HTTPS_ONLY = "https_only";
    public static final String BLOCK_THIRD_PARTY = "block_third_party";
    public static final String JS = "javascript";
    public static final String IMAGES = "load_images";
    public static final String DO_NOT_TRACK = "do_not_track";
    public static final String DESKTOP = "desktop_site";

    private Prefs() {
    }

    private static SharedPreferences get(Context ctx) {
        return ctx.getApplicationContext()
                .getSharedPreferences("helium_prefs", Context.MODE_PRIVATE);
    }

    public static boolean bool(Context ctx, String key, boolean def) {
        return get(ctx).getBoolean(key, def);
    }

    public static void setBool(Context ctx, String key, boolean value) {
        get(ctx).edit().putBoolean(key, value).apply();
    }

    public static String str(Context ctx, String key, String def) {
        String v = get(ctx).getString(key, def);
        return v == null ? def : v;
    }

    public static void setStr(Context ctx, String key, String value) {
        get(ctx).edit().putString(key, value).apply();
    }

    public static boolean adblock(Context ctx) { return bool(ctx, ADBLOCK, true); }
    public static boolean httpsOnly(Context ctx) { return bool(ctx, HTTPS_ONLY, true); }
    public static boolean blockThirdParty(Context ctx) { return bool(ctx, BLOCK_THIRD_PARTY, true); }
    public static boolean js(Context ctx) { return bool(ctx, JS, true); }
    public static boolean images(Context ctx) { return bool(ctx, IMAGES, true); }
    public static boolean doNotTrack(Context ctx) { return bool(ctx, DO_NOT_TRACK, true); }
    public static final String FP_SHIELD = "fp_shield";
    public static final String FP_TIMEZONE = "fp_timezone";
    public static final String CLEAR_ON_EXIT = "clear_on_exit";

    public static boolean desktop(Context ctx) { return bool(ctx, DESKTOP, false); }
}
