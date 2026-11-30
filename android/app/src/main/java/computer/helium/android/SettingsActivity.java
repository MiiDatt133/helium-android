package computer.helium.android;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** Every toggle is honest: the summary says what it actually does. */
public class SettingsActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(16));
        root.setBackgroundColor(getColor(R.color.helium_surface));
        scroll.addView(root);

        TextView header = new TextView(this);
        header.setText(R.string.privacy_controls);
        header.setTextSize(20f);
        header.setTextColor(getColor(R.color.helium_text));
        root.addView(header);

        addSwitch(root, R.string.adblock_title, R.string.adblock_summary, Prefs.ADBLOCK, true);
        addSwitch(root, R.string.https_only_title, R.string.https_only_summary,
                Prefs.HTTPS_ONLY, true);
        addSwitch(root, R.string.third_party_title, R.string.third_party_summary,
                Prefs.BLOCK_THIRD_PARTY, true);
        addSwitch(root, R.string.js_title, R.string.js_summary, Prefs.JS, true);
        addSwitch(root, R.string.images_title, R.string.images_summary, Prefs.IMAGES, true);
        addSwitch(root, R.string.dnt_title, R.string.dnt_summary, Prefs.DO_NOT_TRACK, true);
        addSwitch(root, R.string.fp_title, R.string.fp_summary, Prefs.FP_SHIELD, true);
        addSwitch(root, R.string.fp_tz_title, R.string.fp_tz_summary, Prefs.FP_TIMEZONE, true);
        addSwitch(root, R.string.clear_on_exit_title, R.string.clear_on_exit_summary,
                Prefs.CLEAR_ON_EXIT, false);

        TextView seTitle = new TextView(this);
        seTitle.setText(R.string.search_engine_title);
        seTitle.setTextSize(16);
        seTitle.setPadding(0, dp(16), 0, dp(4));
        seTitle.setTextColor(getColor(R.color.helium_text));
        root.addView(seTitle);

        TextView seValue = new TextView(this);
        seValue.setText(engineLabel(Prefs.str(this, "search_engine", "duckduckgo")));
        seValue.setTextSize(13);
        seValue.setTextColor(getColor(R.color.helium_text_dim));
        seValue.setPadding(0, 0, 0, dp(8));
        root.addView(seValue);

        seValue.setOnClickListener(v -> {
            String[] ids = {"duckduckgo", "google", "startpage", "brave", "custom"};
            String[] names = {"DuckDuckGo", "Google", "Startpage", "Brave Search",
                    "Custom… (" + Prefs.str(this, "search_custom_name", "not set") + ")"};
            new android.app.AlertDialog.Builder(this)
                    .setTitle(R.string.search_engine_title)
                    .setItems(names, (d, which) -> {
                        if ("custom".equals(ids[which])) {
                            editCustomEngine(seValue);
                            return;
                        }
                        Prefs.setStr(this, "search_engine", ids[which]);
                        seValue.setText(names[which]);
                    })
                    .show();
        });

        TextView about = new TextView(this);
        about.setText(R.string.about_summary);
        about.setTextColor(getColor(R.color.helium_text_dim));
        about.setPadding(0, dp(24), 0, dp(8));
        root.addView(about);

        TextView version = new TextView(this);
        version.setText(getString(R.string.version_label) + " " + BuildConfig.VERSION_NAME
                + "  \u2022  blocklist " + AdBlocker.size() + " hosts");
        version.setTextColor(getColor(R.color.helium_text_dim));
        root.addView(version);

        setContentView(scroll);
    }

    private void addSwitch(LinearLayout parent, int title, int summary, String key, boolean def) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(12), 0, dp(12));

        Switch toggle = new Switch(this);
        toggle.setText(title);
        toggle.setTextColor(getColor(R.color.helium_text));
        toggle.setChecked(Prefs.bool(this, key, def));
        toggle.setOnCheckedChangeListener((b, checked) -> Prefs.setBool(this, key, checked));
        box.addView(toggle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView desc = new TextView(this);
        desc.setText(summary);
        desc.setTextSize(12f);
        desc.setTextColor(getColor(R.color.helium_text_dim));
        desc.setGravity(Gravity.START);
        box.addView(desc);

        parent.addView(box);
    }


    private void editCustomEngine(TextView seValue) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(0));

        EditText name = new EditText(this);
        name.setHint("Name (e.g. Searx)");
        name.setText(Prefs.str(this, "search_custom_name", ""));
        box.addView(name);

        EditText tpl = new EditText(this);
        tpl.setHint("URL with %s, e.g. https://searx.be/search?q=%s");
        tpl.setText(Prefs.str(this, "search_custom_url", ""));
        box.addView(tpl);

        new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.search_engine_title)
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String t = tpl.getText().toString().trim();
                    if (!t.contains("%s")) {
                        android.widget.Toast.makeText(this, "URL must contain %s",
                                android.widget.Toast.LENGTH_LONG).show();
                        return;
                    }
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) n = "Custom";
                    Prefs.setStr(this, "search_custom_name", n);
                    Prefs.setStr(this, "search_custom_url", t);
                    Prefs.setStr(this, "search_engine", "custom");
                    seValue.setText(n);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private String engineLabel(String id) {
        switch (id) {
            case "google": return "Google";
            case "startpage": return "Startpage";
            case "brave": return "Brave Search";
            case "custom": return Prefs.str(this, "search_custom_name", "Custom");
            default: return "DuckDuckGo";
        }
    }


    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
