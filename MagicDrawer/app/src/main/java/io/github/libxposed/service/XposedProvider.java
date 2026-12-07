package io.github.libxposed.service;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

/** libxposed provider stub — manifest declares it, LSPosed overrides the real impl. */
public class XposedProvider extends ContentProvider {
    @Override
    public boolean onCreate() {
        Log.i("MagicDrawer", "XposedProvider created (stub)");
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] p, String s, String[] a, String o) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues v) {
        return null;
    }

    @Override
    public int delete(Uri uri, String s, String[] a) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues v, String s, String[] a) {
        return 0;
    }

    @Override
    public Bundle call(String m, String arg, Bundle e) {
        return null;
    }
}