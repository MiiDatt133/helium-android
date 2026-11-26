package computer.helium.android;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/** Local-only history + bookmarks. Nothing is synced or uploaded. */
public class Db extends SQLiteOpenHelper {
    private static final String NAME = "helium.db";
    private static final int VERSION = 1;
    private static Db instance;

    public static class Row {
        public final long id;
        public final String title;
        public final String url;

        Row(long id, String title, String url) {
            this.id = id;
            this.title = title == null ? "" : title;
            this.url = url == null ? "" : url;
        }
    }

    private Db(Context ctx) {
        super(ctx.getApplicationContext(), NAME, null, VERSION);
    }

    public static synchronized Db get(Context ctx) {
        if (instance == null) instance = new Db(ctx);
        return instance;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE history (id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + " title TEXT, url TEXT NOT NULL, visited INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE bookmarks (id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + " title TEXT, url TEXT NOT NULL UNIQUE, created INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX idx_history_visited ON history(visited)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // v1 is the first schema; nothing to migrate yet.
    }

    // ---- history ----

    public void recordVisit(String title, String url) {
        if (url == null || url.isEmpty() || url.startsWith("about:")) return;
        ContentValues v = new ContentValues();
        v.put("title", title == null ? "" : title);
        v.put("url", url);
        v.put("visited", System.currentTimeMillis());
        getWritableDatabase().insert("history", null, v);
    }

    public List<Row> history() {
        return query("SELECT id, title, url FROM history ORDER BY visited DESC LIMIT 200");
    }

    public void clearHistory() {
        getWritableDatabase().delete("history", null, null);
    }

    public void deleteHistory(long id) {
        getWritableDatabase().delete("history", "id=?", new String[]{String.valueOf(id)});
    }

    // ---- bookmarks ----

    public void addBookmark(String title, String url) {
        ContentValues v = new ContentValues();
        v.put("title", title == null ? "" : title);
        v.put("url", url);
        v.put("created", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("bookmarks", null, v,
                SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void removeBookmark(String url) {
        getWritableDatabase().delete("bookmarks", "url=?", new String[]{url});
    }

    public boolean isBookmarked(String url) {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT 1 FROM bookmarks WHERE url=? LIMIT 1", new String[]{url})) {
            return c.moveToFirst();
        }
    }

    public List<Row> bookmarks() {
        return query("SELECT id, title, url FROM bookmarks ORDER BY created DESC");
    }

    private List<Row> query(String sql) {
        List<Row> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(sql, null)) {
            while (c.moveToNext()) {
                out.add(new Row(c.getLong(0), c.getString(1), c.getString(2)));
            }
        }
        return out;
    }
}
