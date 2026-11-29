package com.newtube.mobile.ui.meetune;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * MEETUNE(local music, issue #383): the songs already on the phone (any app's, any folder the system
 * indexes), read from MediaStore. A song's id is {@code local:<MediaStore id>}: MeeTune.offline plays
 * it from its file, so it works in a queue, a phone playlist and History like any song, with no network.
 */
final class MeeTuneLocal {
    /** The Library's Phone music card and page. */
    static final String PAGE = "meetune:local";
    private static final String PREFIX = "local:";
    static final int REQUEST = 383;

    private MeeTuneLocal() {
    }

    static boolean is(@Nullable String videoId) {
        return videoId != null && videoId.startsWith(PREFIX);
    }

    /** The file of a {@code local:} song. */
    static String uri(String videoId) {
        return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                Long.parseLong(videoId.substring(PREFIX.length()))).toString();
    }

    static String permission() {
        return Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    static boolean allowed(Context context) {
        return context.checkSelfPermission(permission()) == PackageManager.PERMISSION_GRANTED;
    }

    /** Every song on the phone, A to Z; empty without the permission. Off the main thread. */
    static List<MusicApi.Shelf> songs(Context context) {
        MusicApi.Shelf shelf = new MusicApi.Shelf();
        if (allowed(context)) {
            String[] columns = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION};
            try (Cursor c = context.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, columns,
                    MediaStore.Audio.Media.IS_MUSIC + " != 0", null, MediaStore.Audio.Media.TITLE + " COLLATE NOCASE")) {
                while (c != null && c.moveToNext()) {
                    MusicApi.Item item = new MusicApi.Item();
                    item.kind = MusicApi.SONG;
                    item.videoId = PREFIX + c.getLong(0);
                    item.title = c.getString(1);
                    String artist = c.getString(2);
                    item.artist = artist == null || MediaStore.UNKNOWN_STRING.equals(artist) ? null : artist;
                    item.subtitle = item.artist;
                    item.album = c.getString(3);
                    item.art = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), c.getLong(4)).toString();
                    long ms = c.getLong(5);
                    item.duration = ms > 0 ? String.format(Locale.ROOT, "%d:%02d", ms / 60000, ms / 1000 % 60) : null;
                    shelf.items.add(item);
                }
            } catch (RuntimeException e) {
                android.util.Log.w("MeeTuneLocal", "query failed: " + e);
            }
        }
        List<MusicApi.Shelf> shelves = new ArrayList<>();
        if (!shelf.items.isEmpty()) shelves.add(shelf);
        return shelves;
    }
}
