package computer.helium.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.webkit.WebChromeClient;
import android.view.WindowManager;
import android.content.pm.ActivityInfo;
import android.os.Environment;
import android.text.InputType;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.URLUtil;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity implements Tab.Listener {
    private static final int REQ_WRITE = 1001;

    private LinearLayout root;
    private EditText omnibox;
    private ProgressBar progress;
    private ImageButton reloadBtn;
    private ImageButton starBtn;
    private FrameLayout content;
    private LinearLayout tabStrip;
    private LinearLayout findBar;
    private EditText findInput;
    private Button findNext;
    private Button findPrev;

    private final List<Tab> tabs = new ArrayList<>();
    private int current = -1;
    private String pendingDownloadUrl;
    private View ntpView;
    private LinearLayout bottomNav;
    private ImageButton menuBtn;
    private ImageView lockIcon;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Locale is pinned in HeliumApp.attachBaseContext(), which runs before
        // the WebView engine starts and is therefore actually effective.
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
        restoreSession();
        if (tabs.isEmpty()) newTab(false, UrlUtils.HOME);
        openFromIntent(getIntent());
    }

    // ---------- UI ----------

    private View buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.helium_surface));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(6), dp(8), dp(6));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackgroundResource(R.drawable.bg_omnibox);
        box.setPadding(dp(12), 0, dp(8), 0);

        lockIcon = new ImageView(this);
        lockIcon.setImageResource(R.drawable.ic_search);
        lockIcon.setColorFilter(getColor(R.color.helium_text_dim));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(16), dp(16));
        ilp.rightMargin = dp(8);
        box.addView(lockIcon, ilp);

        omnibox = new EditText(this);
        omnibox.setSingleLine(true);
        omnibox.setImeOptions(EditorInfo.IME_ACTION_GO);
        omnibox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        omnibox.setHint(R.string.url_hint);
        omnibox.setTextColor(getColor(R.color.helium_text));
        omnibox.setHintTextColor(getColor(R.color.helium_text_dim));
        omnibox.setBackground(null);
        omnibox.setTextSize(15f);
        omnibox.setPadding(0, dp(8), 0, dp(8));
        box.addView(omnibox, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        olp.leftMargin = dp(2);
        olp.rightMargin = dp(2);
        olp.weight = 1f;
        bar.addView(box, olp);
        omnibox.setOnEditorActionListener((v, actionId, event) -> {
            String text = omnibox.getText().toString();
            navigate(text);
            return true;
        });

        reloadBtn = iconButton(R.drawable.ic_reload, v -> {
            Tab t = currentTab();
            if (t == null) return;
            if (t.isLoading()) t.stop();
            else t.reload();
        });
        starBtn = iconButton(R.drawable.ic_star, v -> toggleBookmark());
        bar.addView(starBtn);
        bar.addView(iconButton(R.drawable.ic_tabs, v -> showTabs()));
        menuBtn = iconButton(R.drawable.ic_menu, v -> showMenu());
        bar.addView(menuBtn);

        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));


        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        root.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));

        HorizontalScrollView stripScroll = new HorizontalScrollView(this);
        stripScroll.setHorizontalScrollBarEnabled(false);
        tabStrip = new LinearLayout(this);
        tabStrip.setOrientation(LinearLayout.HORIZONTAL);
        stripScroll.addView(tabStrip);
        root.addView(stripScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        findBar = new LinearLayout(this);
        findBar.setOrientation(LinearLayout.HORIZONTAL);
        findBar.setBackgroundResource(R.drawable.bg_findbar);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.leftMargin = dp(8);
        flp.rightMargin = dp(8);
        flp.bottomMargin = dp(6);
        findBar.setLayoutParams(flp);
        findBar.setPadding(dp(8), dp(2), dp(4), dp(2));
        findBar.setGravity(Gravity.CENTER_VERTICAL);
        findBar.setVisibility(View.GONE);
        findInput = new EditText(this);
        findInput.setSingleLine(true);
        findInput.setHint(R.string.find_in_page);
        findBar.addView(findInput, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        findNext = new Button(this);
        findNext.setText(R.string.find_next);
        findNext.setOnClickListener(v -> find(true));
        findBar.addView(findNext);
        findPrev = new Button(this);
        findPrev.setText(R.string.find_prev);
        findPrev.setOnClickListener(v -> find(false));
        findBar.addView(findPrev);
        Button findClose = new Button(this);
        findClose.setText(R.string.find_close);
        findClose.setOnClickListener(v -> closeFind());
        findInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                Tab t = currentTab();
                if (t == null) return;
                String q = e.toString();
                if (q.isEmpty()) t.web().clearMatches();
                else t.web().findAllAsync(q);
            }
        });
        findBar.addView(findClose);
        root.addView(findBar);

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.setBackgroundColor(getColor(R.color.helium_surface));
        nav.setPadding(dp(8), dp(4), dp(8), dp(6));

        nav.addView(iconButton(R.drawable.ic_back, v -> goBack()));
        nav.addView(iconButton(R.drawable.ic_forward, v -> goForward()));
        nav.addView(reloadBtn);

        View spacer = new View(this);
        nav.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        nav.addView(iconButton(R.drawable.ic_close, v -> closeTab(current)));

        root.addView(nav, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        bottomNav = nav;

        return root;
    }

    private ImageButton iconButton(int drawable, View.OnClickListener l) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(drawable);
        b.setColorFilter(getColor(R.color.helium_text));
        android.util.TypedValue tv = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true);
        b.setBackgroundResource(tv.resourceId);
        b.setPadding(dp(8), dp(8), dp(8), dp(8));
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        b.setOnClickListener(l);
        return b;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }



    private void syncNewTabPage(Tab tab) {
        if (tab == null || tab != currentTab()) return;
        boolean home = UrlUtils.isHome(tab.url());
        if (home && ntpView == null) {
            ntpView = buildNewTabPage();
            content.addView(ntpView);
        } else if (!home && ntpView != null) {
            content.removeView(ntpView);
            ntpView = null;
        }
    }

    // ---------- new tab page ----------

    private View buildNewTabPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        page.setBackgroundColor(getColor(R.color.helium_bg));
        page.setPadding(dp(24), dp(24), dp(24), dp(24));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        page.addView(logo, new LinearLayout.LayoutParams(dp(72), dp(72)));

        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextSize(28);
        title.setTextColor(getColor(R.color.helium_text));
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(12);
        page.addView(title, tlp);

        EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setHint(R.string.url_hint);
        search.setImeOptions(EditorInfo.IME_ACTION_GO);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        search.setBackgroundResource(R.drawable.bg_omnibox);
        search.setPadding(dp(16), dp(12), dp(16), dp(12));
        search.setTextColor(getColor(R.color.helium_text));
        search.setHintTextColor(getColor(R.color.helium_text_dim));
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.topMargin = dp(28);
        page.addView(search, elp);
        search.setOnEditorActionListener((v, actionId, ev) -> {
            String q = search.getText().toString().trim();
            if (q.isEmpty()) return true;
            Tab t = currentTab();
            if (t != null) t.load(UrlUtils.normalize(this, q));
            return true;
        });

        LinearLayout quick = new LinearLayout(this);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        quick.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qlp.topMargin = dp(20);
        page.addView(quick, qlp);

        String[][] sites = {
                {"DuckDuckGo", "https://duckduckgo.com"},
                {"Wikipedia", "https://wikipedia.org"},
                {"GitHub", "https://github.com"},
        };
        for (String[] site : sites) {
            TextView chip = new TextView(this);
            chip.setText(site[0]);
            chip.setTextSize(13);
            chip.setTextColor(getColor(R.color.helium_text));
            chip.setBackgroundResource(R.drawable.bg_chip);
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chipLp.rightMargin = dp(6);
            chip.setLayoutParams(chipLp);
            chip.setPadding(dp(16), dp(10), dp(16), dp(10));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = dp(8);
            chip.setOnClickListener(v -> {
                Tab t = currentTab();
                if (t != null) t.load(site[1]);
            });
            quick.addView(chip, clp);
        }

        return page;
    }

    // ---------- tabs ----------

    private Tab currentTab() {
        if (current < 0 || current >= tabs.size()) return null;
        return tabs.get(current);
    }

    private void newTab(boolean incognito, String url) {
        Tab tab = new Tab(this, incognito);
        tab.setListener(this);
        setupDownloads(tab);
        tabs.add(tab);
        current = tabs.size() - 1;
        if (url != null) tab.load(url);
        // A null url means "restored, do not navigate yet". Setting the URL to
        // HOME here would overwrite the saved address and lose the tab.
        else if (!tab.hasUrl()) tab.setUrl(UrlUtils.HOME);
        attachCurrent();
        renderTabStrip();
    }

    private void attachCurrent() {
        content.removeAllViews();
        Tab tab = currentTab();
        if (tab == null) return;
        View w = tab.web();
        if (w.getParent() != null) ((ViewGroup) w.getParent()).removeView(w);
        content.addView(w, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ntpView = null;
        if (tab.needsLoad()) tab.load(tab.url());
        if (UrlUtils.isHome(tab.url())) {
            ntpView = buildNewTabPage();
            content.addView(ntpView);
        }
        omnibox.setText(UrlUtils.pretty(tab.url().isEmpty() ? UrlUtils.HOME : tab.url()));
        refreshStar(tab);
    }

    private void selectTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        current = index;
        attachCurrent();
        renderTabStrip();
    }

    private void closeTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        Tab tab = tabs.remove(index);
        tab.destroy();
        if (tabs.isEmpty()) {
            newTab(false, UrlUtils.HOME);
            return;
        }
        current = Math.min(index, tabs.size() - 1);
        attachCurrent();
        renderTabStrip();
    }

    private void renderTabStrip() {
        tabStrip.removeAllViews();
        for (int i = 0; i < tabs.size(); i++) {
            final int index = i;
            Tab t = tabs.get(i);
            TextView chip = new TextView(this);
            String label = t.incognito() ? "\uD83D\uDD75 " : "";
            label += t.title().isEmpty() ? UrlUtils.pretty(t.url().isEmpty() ? "new tab" : t.url())
                    : t.title();
            if (label.length() > 18) label = label.substring(0, 18) + "\u2026";
            chip.setText(label);
            chip.setSingleLine(true);
            chip.setPadding(dp(10), dp(6), dp(10), dp(6));
            chip.setTextColor(getColor(i == current ? R.color.helium_text : R.color.helium_text_dim));
            chip.setBackgroundColor(i == current ? getColor(R.color.helium_surface_alt)
                    : Color.TRANSPARENT);
            chip.setOnClickListener(v -> selectTab(index));
            chip.setOnLongClickListener(v -> {
                closeTab(index);
                return true;
            });
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.HORIZONTAL);
            cell.setGravity(Gravity.CENTER_VERTICAL);
            cell.addView(chip);
            TextView close = new TextView(this);
            close.setText("\u00D7");
            close.setTextColor(getColor(R.color.helium_text_dim));
            close.setPadding(dp(8), dp(6), dp(8), dp(6));
            close.setOnClickListener(v -> closeTab(index));
            cell.addView(close);
            tabStrip.addView(cell);
        }
    }

    private void showTabs() {
        String[] labels = new String[tabs.size() + 2];
        for (int i = 0; i < tabs.size(); i++) {
            Tab t = tabs.get(i);
            labels[i] = (t.incognito() ? "[incognito] " : "") +
                    (t.title().isEmpty() ? UrlUtils.pretty(t.url()) : t.title());
        }
        labels[tabs.size()] = getString(R.string.new_tab);
        labels[tabs.size() + 1] = getString(R.string.new_incognito_tab);
        new AlertDialog.Builder(this)
                .setTitle(R.string.tabs)
                .setItems(labels, (d, which) -> {
                    if (which < tabs.size()) selectTab(which);
                    else if (which == tabs.size()) newTab(false, UrlUtils.HOME);
                    else newTab(true, UrlUtils.HOME);
                })
                .show();
    }

    // ---------- navigation ----------

    private void navigate(String input) {
        Tab t = currentTab();
        if (t == null) {
            newTab(false, UrlUtils.normalize(this, input));
            return;
        }
        String url = UrlUtils.normalize(this, input);
        t.load(url);
        hideKeyboard();
        omnibox.clearFocus();
    }

    private void goBack() {
        Tab t = currentTab();
        if (t != null && t.canGoBack()) t.goBack();
        else finish();
    }

    private void goForward() {
        Tab t = currentTab();
        if (t != null) t.goForward();
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(omnibox.getWindowToken(), 0);
    }

    // ---------- menu ----------

    private void showMenu() {
        String[] items = {
                getString(R.string.new_tab),
                getString(R.string.new_incognito_tab),
                getString(R.string.add_bookmark),
                getString(R.string.bookmarks),
                getString(R.string.history),
                getString(R.string.downloads),
                getString(R.string.find_in_page),
                getString(R.string.share),
                getString(R.string.copy_link),
                getString(R.string.desktop_site),
                getString(R.string.reader_mode),
                getString(R.string.export_bookmarks),
                getString(R.string.settings),
                getString(R.string.clear_data),
        };
        new AlertDialog.Builder(this)
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 0: newTab(false, UrlUtils.HOME); break;
                        case 1: newTab(true, UrlUtils.HOME); break;
                        case 2: toggleBookmark(); break;
                        case 3: showBookmarks(); break;
                        case 4: showHistory(); break;
                        case 5: showDownloads(); break;
                        case 6: openFind(); break;
                        case 7: sharePage(); break;
                        case 8: copyLink(); break;
                        case 9: toggleDesktop(); break;
                        case 10: toggleReader(); break;
                        case 11: exportBookmarks(); break;
                        case 12: startActivity(new Intent(this, SettingsActivity.class)); break;
                        case 13: confirmClearData(); break;
                    }
                })
                .show();
    }


    /**
     * Reader mode: strip navigation, ads and sidebars with a readability-style
     * heuristic, then keep only the densest text container.
     */
    private void toggleReader() {
        Tab t = currentTab();
        if (t == null || t.url().isEmpty()) return;
        if (t.isReader()) {
            t.exitReader();
            return;
        }
        t.enterReader();
    }

    /** Write bookmarks to a Netscape bookmark file so other browsers can import it. */
    private void exportBookmarks() {
        java.util.List<Db.Row> rows = Db.get(this).bookmarks();
        if (rows.isEmpty()) {
            toast(getString(R.string.no_bookmarks));
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE NETSCAPE-Bookmark-file-1>\n");
        sb.append("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">\n");
        sb.append("<TITLE>Bookmarks</TITLE>\n<H1>Bookmarks</H1>\n<DL><p>\n");
        for (Db.Row r : rows) {
            sb.append("    <DT><A HREF=\"").append(esc(r.url)).append("\">")
              .append(esc(r.title)).append("</A>\n");
        }
        sb.append("</DL><p>\n");
        try {
            java.io.File dir = getExternalFilesDir(null);
            if (dir == null) dir = getFilesDir();
            java.io.File out = new java.io.File(dir, "bookmarks.html");
            try (java.io.FileWriter w = new java.io.FileWriter(out)) {
                w.write(sb.toString());
            }
            toast(getString(R.string.exported_to, out.getAbsolutePath()));
        } catch (Exception e) {
            toast(getString(R.string.page_failed));
        }
    }

    private static String esc(String v) {
        return v.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;");
    }

    private void toggleBookmark() {
        Tab t = currentTab();
        if (t == null || t.url().isEmpty()) return;
        Db db = Db.get(this);
        if (db.isBookmarked(t.url())) {
            db.removeBookmark(t.url());
            toast(getString(R.string.bookmark_removed));
        } else {
            db.addBookmark(t.title(), t.url());
            toast(getString(R.string.bookmark_added));
        }
    }

    private void showBookmarks() {
        final List<Db.Row> rows = Db.get(this).bookmarks();
        if (rows.isEmpty()) {
            toast(getString(R.string.no_bookmarks));
            return;
        }
        String[] labels = new String[rows.size()];
        for (int i = 0; i < rows.size(); i++) labels[i] = rows.get(i).title;
        new AlertDialog.Builder(this)
                .setTitle(R.string.bookmarks)
                .setItems(labels, (d, which) -> {
                    Tab t = currentTab();
                    if (t != null) t.load(rows.get(which).url);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showHistory() {
        final List<Db.Row> rows = Db.get(this).history();
        if (rows.isEmpty()) {
            toast(getString(R.string.no_history));
            return;
        }
        String[] labels = new String[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            labels[i] = rows.get(i).title.isEmpty() ? rows.get(i).url : rows.get(i).title;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.history)
                .setItems(labels, (d, which) -> {
                    Tab t = currentTab();
                    if (t != null) t.load(rows.get(which).url);
                })
                .setNeutralButton(R.string.clear_history, (d, w) -> {
                    Db.get(this).clearHistory();
                    toast(getString(R.string.history_cleared));
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showDownloads() {
        DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) return;
        DownloadManager.Query q = new DownloadManager.Query();
        q.setFilterByStatus(DownloadManager.STATUS_SUCCESSFUL);
        List<String> names = new ArrayList<>();
        try (android.database.Cursor c = dm.query(q)) {
            while (c != null && c.moveToNext()) {
                String title = c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE));
                names.add(title);
            }
        }
        if (names.isEmpty()) {
            toast(getString(R.string.no_downloads));
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.downloads)
                .setItems(names.toArray(new String[0]), null)
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void openFind() {
        findBar.setVisibility(View.VISIBLE);
        findInput.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(findInput, InputMethodManager.SHOW_IMPLICIT);
    }

    private void closeFind() {
        findBar.setVisibility(View.GONE);
        Tab t = currentTab();
        if (t != null) t.web().clearMatches();
    }

    private void find(boolean forward) {
        Tab t = currentTab();
        if (t == null) return;
        String q = findInput.getText().toString();
        if (q.isEmpty()) return;
        if (forward) t.web().findNext(true);
        else t.web().findNext(false);
    }

    private void sharePage() {
        Tab t = currentTab();
        if (t == null) return;
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, t.url());
        startActivity(Intent.createChooser(i, getString(R.string.share)));
    }

    private void copyLink() {
        Tab t = currentTab();
        if (t == null) return;
        android.content.ClipboardManager cm =
                (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(android.content.ClipData.newPlainText("url", t.url()));
            toast(getString(R.string.link_copied));
        }
    }

    private void toggleDesktop() {
        boolean now = !Prefs.desktop(this);
        Prefs.setBool(this, Prefs.DESKTOP, now);
        toast(now ? getString(R.string.desktop_on) : getString(R.string.desktop_off));
        Tab t = currentTab();
        if (t != null) t.reload();
    }

    private void confirmClearData() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.clear_data)
                .setMessage(R.string.clear_data_confirm)
                .setPositiveButton(R.string.ok, (d, w) -> clearData())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void clearData() {
        CookieManager.getInstance().removeAllCookies(null);
        CookieManager.getInstance().flush();
        WebStorage.getInstance().deleteAllData();
        Db.get(this).clearHistory();
        toast(getString(R.string.data_cleared));
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }


    // ---------- fullscreen video ----------

    private View fullscreenView;
    private WebChromeClient.CustomViewCallback fullscreenCallback;

    @Override
    public void onFullscreen(Tab tab, View view, WebChromeClient.CustomViewCallback callback) {
        if (fullscreenView != null) return;
        fullscreenView = view;
        fullscreenCallback = callback;
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        FrameLayout decor = (FrameLayout) getWindow().getDecorView();
        decor.addView(fullscreenView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.setVisibility(View.GONE);
    }

    @Override
    public void onExitFullscreen(Tab tab) {
        if (fullscreenView == null) return;
        FrameLayout decor = (FrameLayout) getWindow().getDecorView();
        decor.removeView(fullscreenView);
        fullscreenView = null;
        root.setVisibility(View.VISIBLE);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        if (fullscreenCallback != null) {
            fullscreenCallback.onCustomViewHidden();
            fullscreenCallback = null;
        }
    }


    // ---------- session persistence (normal tabs only) ----------

    private void saveSession() {
        StringBuilder sb = new StringBuilder();
        for (Tab t : tabs) {
            if (t.incognito() || UrlUtils.isHome(t.url())) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(t.url());
        }
        Prefs.setStr(this, "session", sb.toString());
    }

    private void restoreSession() {
        String saved = Prefs.str(this, "session", "");
        if (saved.isEmpty()) return;
        String[] urls = saved.split("\n");
        // Rebuilding every tab used to create and immediately navigate a WebView
        // per saved tab, all before the first frame. Only the tab that ends up
        // in front is loaded now; the rest are loaded when first selected.
        for (int i = 0; i < urls.length; i++) {
            String u = urls[i].trim();
            if (u.isEmpty()) continue;
            newTab(false, i == urls.length - 1 ? u : null);
            if (i != urls.length - 1) tabs.get(tabs.size() - 1).setUrl(u);
        }
    }

    // ---------- downloads ----------

    private void setupDownloads(Tab tab) {
        tab.web().setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent, String contentDisposition,
                                        String mimetype, long contentLength) {
                startDownload(url, userAgent, contentDisposition, mimetype);
            }
        });
    }

    private void startDownload(String url, String userAgent, String disposition, String mime) {
        if (url != null && (url.startsWith("blob:") || url.startsWith("data:"))) {
            toast("This download needs a page-side save (blob URL)");
            return;
        }
        String name = android.webkit.URLUtil.guessFileName(url, disposition, mime);
        if (name == null || name.trim().isEmpty()) name = "download";
        try {
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
            r.setMimeType(mime != null && !mime.isEmpty() ? mime : "application/octet-stream");
            if (userAgent != null && !userAgent.isEmpty()) r.addRequestHeader("User-Agent", userAgent);
            r.setTitle(name);
            r.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            try {
                r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            } catch (Exception e) {
                r.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, name);
            }
            DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm == null) {
                toast("Download manager unavailable");
                return;
            }
            dm.enqueue(r);
            toast(getString(R.string.download_started) + ": " + name);
        } catch (Exception e) {
            toast("Download failed: " + e.getMessage());
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_WRITE && results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED && pendingDownloadUrl != null) {
            String url = pendingDownloadUrl;
            pendingDownloadUrl = null;
            startDownload(url, "", "", "application/octet-stream");
        }
    }

    // ---------- Tab.Listener ----------

    @Override
    public void onTitle(Tab tab, String title) {
        if (tab == currentTab()) renderTabStrip();
    }

    @Override
    public void onUrl(Tab tab, String url) {
        if (tab == currentTab()) {
            if (!tab.incognito() && !UrlUtils.isHome(url)) {
                Db.get(this).recordVisit(tab.title(), url);
            }
            omnibox.setText(UrlUtils.pretty(url));
            refreshStar(tab);
            syncNewTabPage(tab);
            if (lockIcon != null) {
                lockIcon.setImageResource(url.startsWith("https://")
                        ? R.drawable.ic_lock : R.drawable.ic_search);
            }
            if (reloadBtn != null) reloadBtn.setImageResource(
                    R.drawable.ic_reload);
            renderTabStrip();
        }
    }

    @Override
    public void onProgress(Tab tab, int p) {
        if (tab != currentTab()) return;
        progress.setVisibility(p < 100 ? View.VISIBLE : View.GONE);
        progress.setProgress(p);
    }

    @Override
    public void onNewWindow(Tab tab, String url, boolean incognito) {
        newTab(incognito, url);
    }

    private void refreshStar(Tab tab) {
        if (starBtn == null || tab == null) return;
        boolean on = !tab.url().isEmpty() && Db.get(this).isBookmarked(tab.url());
        starBtn.setImageResource(on ? R.drawable.ic_star_filled
                : R.drawable.ic_star);
    }

    @Override
    public void onFinished(Tab tab, String url) {
        if (tab == currentTab()) {
            omnibox.setText(UrlUtils.pretty(url));
            renderTabStrip();
        }
    }

    // ---------- lifecycle ----------

    @Override
    public void onBackPressed() {
        if (findBar.getVisibility() == View.VISIBLE) {
            closeFind();
            return;
        }
        Tab t = currentTab();
        if (t != null && t.canGoBack()) t.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onPause() {
        saveSession();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        for (Tab t : tabs) t.applyPrefs();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openFromIntent(intent);
    }

    private void openFromIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        String url = null;
        if (Intent.ACTION_VIEW.equals(action) && intent.getData() != null) {
            url = intent.getData().toString();
        } else if (Intent.ACTION_WEB_SEARCH.equals(action)) {
            url = intent.getStringExtra(android.app.SearchManager.QUERY);
        } else if (Intent.ACTION_SEND.equals(action)) {
            url = intent.getStringExtra(Intent.EXTRA_TEXT);
        }
        if (url == null || url.trim().isEmpty()) return;
        newTab(false, UrlUtils.normalize(this, url.trim()));
    }

    @Override
    protected void onDestroy() {
        if (Prefs.bool(this, Prefs.CLEAR_ON_EXIT, false)) {
            CookieManager.getInstance().removeAllCookies(null);
            CookieManager.getInstance().flush();
            WebStorage.getInstance().deleteAllData();
            Db.get(this).clearHistory();
            Prefs.setStr(this, "session", "");
        }
        for (Tab t : tabs) t.destroy();
        tabs.clear();
        super.onDestroy();
    }
}
