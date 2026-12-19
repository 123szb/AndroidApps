package cn.androidapps.update;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.ArrayList;

/** Only the installer receiving a URI grant can read the verified APK. */
public final class ApkProvider extends ContentProvider {
    static final String MIME = "application/vnd.android.package-archive";

    static File apk(Context c, String digest) {
        if (!digest.matches("[a-f0-9]{64}")) throw new IllegalArgumentException();
        return new File(c.getCacheDir(), "update-" + digest + ".apk");
    }

    private File file(Uri uri) {
        return apk(getContext(), uri.getLastPathSegment());
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return MIME; }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) {
        if (columns == null) columns = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        ArrayList<String> keys = new ArrayList<>();
        ArrayList<Object> values = new ArrayList<>();
        for (String key : columns) {
            if (OpenableColumns.DISPLAY_NAME.equals(key)) values.add("update.apk");
            else if (OpenableColumns.SIZE.equals(key)) values.add(file(uri).length());
            else continue;
            keys.add(key);
        }
        MatrixCursor cursor = new MatrixCursor(keys.toArray(new String[0]));
        cursor.addRow(values);
        return cursor;
    }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues v, String w, String[] a) { throw new UnsupportedOperationException(); }
}
