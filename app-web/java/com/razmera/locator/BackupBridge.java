package com.razmera.locator;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.webkit.JavascriptInterface;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Keeps a copy of the user's names OUTSIDE the app's private storage, so an
 * uninstall or a cleared cache does not take the data with it.
 *
 * Primary copy: Downloads/Razmera/razmera-locator-backup.json (MediaStore on
 * Android 10+, plain file on older versions). Second copy: the app's external
 * files dir, which survives an app update.
 */
public class BackupBridge {
    private static final String FILE_NAME = "razmera-locator-backup.json";
    private static final String RELATIVE = "Download/Razmera";

    private final Context ctx;

    BackupBridge(Context context) {
        ctx = context.getApplicationContext();
    }

    @JavascriptInterface
    public void save(String json) {
        if (json == null) return;
        saveToAppExternal(json);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) saveMediaStore(json);
            else saveLegacy(json);
        } catch (Exception ignored) {
            // the app-external copy above is still there
        }
    }

    @JavascriptInterface
    public String load() {
        String text = readMediaStore();
        if (text != null && text.length() > 0) return text;
        text = readLegacy();
        if (text != null && text.length() > 0) return text;
        return readAppExternal();
    }

    @JavascriptInterface
    public String location() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return "Download/Razmera/" + FILE_NAME;
        return Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                .getAbsolutePath() + "/" + FILE_NAME;
    }

    // ---------- Android 10+: MediaStore, no permission needed ----------
    private Uri findMediaStore() {
        ContentResolver cr = ctx.getContentResolver();
        Cursor c = cr.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.MediaColumns._ID},
                MediaStore.MediaColumns.DISPLAY_NAME + "=?", new String[]{FILE_NAME}, null);
        try {
            if (c != null && c.moveToFirst()) {
                return ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0));
            }
        } finally {
            if (c != null) c.close();
        }
        return null;
    }

    private void saveMediaStore(String json) throws Exception {
        ContentResolver cr = ctx.getContentResolver();
        Uri item = findMediaStore();
        if (item == null) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, FILE_NAME);
            cv.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH, RELATIVE);
            item = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
        }
        if (item == null) throw new Exception("no media item");
        OutputStream out = cr.openOutputStream(item, "wt");
        if (out == null) throw new Exception("no stream");
        out.write(json.getBytes("UTF-8"));
        out.flush();
        out.close();
    }

    private String readMediaStore() {
        try {
            Uri item = findMediaStore();
            if (item == null) return null;
            InputStream in = ctx.getContentResolver().openInputStream(item);
            if (in == null) return null;
            return readAll(in);
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- Android 9 and older: a plain file in Downloads ----------
    private File legacyFile() {
        File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        return new File(dir, FILE_NAME);
    }

    private void saveLegacy(String json) throws Exception {
        FileOutputStream out = new FileOutputStream(legacyFile());
        out.write(json.getBytes("UTF-8"));
        out.flush();
        out.close();
    }

    private String readLegacy() {
        try {
            File f = legacyFile();
            if (!f.exists()) return null;
            FileInputStream in = new FileInputStream(f);
            return readAll(in);
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- app external files: survives updates ----------
    private File appFile() {
        File dir = ctx.getExternalFilesDir(null);
        if (dir == null) dir = ctx.getFilesDir();
        return new File(dir, FILE_NAME);
    }

    private void saveToAppExternal(String json) {
        try {
            FileOutputStream out = new FileOutputStream(appFile());
            out.write(json.getBytes("UTF-8"));
            out.flush();
            out.close();
        } catch (Exception ignored) {
        }
    }

    private String readAppExternal() {
        try {
            File f = appFile();
            if (!f.exists()) return "";
            FileInputStream in = new FileInputStream(f);
            String text = readAll(in);
            return text == null ? "" : text;
        } catch (Exception e) {
            return "";
        }
    }

    private String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toString("UTF-8");
    }
}
