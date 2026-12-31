package com.kaitube;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/**
 * Lightweight, zero-dependency read-only ContentProvider that safely serves
 * downloaded KaiTube update APKs from {@code <externalCacheDir>/updates/}
 * to the Android package installer without requiring androidx.core FileProvider.
 */
public final class ApkUpdateProvider extends ContentProvider {

    public static final String AUTHORITY = "com.kaitube.apkupdateprovider";
    public static final String UPDATES_DIR = "updates";
    private static final String APK_MIME = "application/vnd.android.package-archive";

    public static File getUpdatesDir(Context ctx) {
        File base = ctx.getExternalCacheDir();
        if (base == null) {
            base = ctx.getCacheDir();
        }
        File dir = new File(base, UPDATES_DIR);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public static Uri getUriForApk(File apkFile) {
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(UPDATES_DIR)
                .appendPath(apkFile.getName())
                .build();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    private File resolveSafeFile(Uri uri) throws FileNotFoundException {
        Context ctx = getContext();
        if (ctx == null || uri == null) {
            throw new FileNotFoundException("Invalid context or URI");
        }
        String last = uri.getLastPathSegment();
        if (last == null || last.isEmpty() || last.contains("/") || last.contains("\\") || last.contains("..")) {
            throw new FileNotFoundException("Invalid filename");
        }
        if (!last.toLowerCase(java.util.Locale.US).endsWith(".apk")) {
            throw new FileNotFoundException("Only APK files are served");
        }
        File dir = getUpdatesDir(ctx);
        File target = new File(dir, last);
        try {
            String canonDir = dir.getCanonicalPath();
            String canonTarget = target.getCanonicalPath();
            if (!canonTarget.startsWith(canonDir + File.separator)) {
                throw new FileNotFoundException("Path outside updates directory");
            }
        } catch (IOException e) {
            throw new FileNotFoundException("Canonical path check failed");
        }
        if (!target.exists() || !target.isFile()) {
            throw new FileNotFoundException("APK file not found");
        }
        return target;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode == null || !mode.equals("r")) {
            throw new SecurityException("Read-only provider");
        }
        File file = resolveSafeFile(uri);
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return APK_MIME;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        File file;
        try {
            file = resolveSafeFile(uri);
        } catch (FileNotFoundException e) {
            return null;
        }
        String[] cols = (projection != null && projection.length > 0)
                ? projection
                : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor cursor = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) {
                row[i] = file.getName();
            } else if (OpenableColumns.SIZE.equals(cols[i])) {
                row[i] = file.length();
            }
        }
        cursor.addRow(row);
        return cursor;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("Read-only provider");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Read-only provider");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Read-only provider");
    }
}
