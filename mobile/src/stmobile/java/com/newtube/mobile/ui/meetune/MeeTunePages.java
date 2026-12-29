package com.newtube.mobile.ui.meetune;

import android.content.Context;
import android.util.Log;

import androidx.annotation.Nullable;

import com.liskovsoft.youtubeapi.web.CookieStore;
import com.liskovsoft.youtubeapi.web.WebSession;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * MEETUBE(issue #719): the Library, its playlists and its albums as last loaded, kept as files, so they open
 * with no network. One file a page, named by the account it was loaded for: accounts never see each other's.
 */
final class MeeTunePages {
    private static final String TAG = "MeeTunePages";
    static final String LIBRARY = "FEmusic_library_landing";
    private static final int MAX_FILES = 200;
    /** Library pages fetched ahead each time the Library loads: the rest come the next times. */
    private static final int AHEAD = 30;
    private static final long DAY_MS = 24 * 3_600_000L;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static volatile boolean sAhead;

    private MeeTunePages() {
    }

    /** A kept playlist: what its card needs, and the songs it holds. */
    static final class Playlist {
        String browseId;
        String title;
        String art;
        final Set<String> songs = new LinkedHashSet<>();
    }

    /** Playlist files already read, by name and date. */
    private static final Map<String, Playlist> READ = new ConcurrentHashMap<>();

    static boolean keeps(String browseId) {
        return LIBRARY.equals(browseId) || browseId.startsWith("VL") || browseId.startsWith("MPRE") || browseId.startsWith("UC");
    }

    private static File dir(Context context) {
        return new File(context.getApplicationContext().getFilesDir(), com.newtube.mobile.Profiles.file("meetune_pages"));
    }

    private static String account(Context context) {
        CookieStore store = MusicApi.signedIn(context) ? WebSession.getCookieStore() : null;
        if (store == null) return "0";
        String id;
        synchronized (store) { // WebSession's lock, as MusicApi.signed
            id = MusicApi.sapisid(store.get(MusicApi.ORIGIN + "/"));
        }
        return id == null ? "0" : Integer.toHexString(id.hashCode()) + "_" + MeeTune.slot(context);
    }

    private static File file(Context context, String browseId, @Nullable String params) {
        return new File(dir(context), account(context) + "." + browseId.replaceAll("[^A-Za-z0-9_-]", "_")
                + (params != null ? "." + Integer.toHexString(params.hashCode()) : ""));
    }

    /** Kept within the last day: no need to fetch it ahead again. */
    private static boolean fresh(Context context, String browseId) {
        return System.currentTimeMillis() - file(context, browseId, null).lastModified() < DAY_MS;
    }

    /** What the account's Library held when it last loaded. */
    static Set<String> libraryIds(Context context) {
        Set<String> ids = new HashSet<>();
        List<MusicApi.Shelf> shelves = read(context, LIBRARY, null);
        if (shelves == null) return ids;
        for (MusicApi.Shelf shelf : shelves) {
            for (MusicApi.Item item : shelf.items) if (item.browseId != null) ids.add(item.browseId);
        }
        return ids;
    }

    /** Best effort: a page that can't be written just isn't there offline. */
    static synchronized void save(Context context, String browseId, @Nullable String params, List<MusicApi.Shelf> shelves) {
        if (shelves.isEmpty()) return; // an odd answer never replaces a good copy
        File file = file(context, browseId, params);
        File part = new File(file.getPath() + ".part");
        try {
            file.getParentFile().mkdirs();
            try (FileOutputStream out = new FileOutputStream(part)) {
                out.write(new JSONObject().put("id", browseId).put("shelves", toJson(shelves)).toString()
                        .getBytes(StandardCharsets.UTF_8));
            }
            if (!part.renameTo(file)) throw new IOException("not renamed");
            prune(file.getParentFile());
        } catch (Exception e) {
            part.delete();
            Log.w(TAG, browseId + " not kept: " + e);
        }
    }

    private static void prune(File dir) {
        File[] files = dir.listFiles();
        if (files == null || files.length <= MAX_FILES) return;
        Map<File, Long> dates = new HashMap<>(); // read once: a date changing under the sort breaks it
        for (File file : files) dates.put(file, file.lastModified());
        Arrays.sort(files, (a, b) -> Long.compare(dates.get(a), dates.get(b)));
        for (int i = 0; i < files.length - MAX_FILES; i++) {
            if (!files[i].getName().endsWith("." + LIBRARY)) files[i].delete();
        }
    }

    /** The page as last loaded, or null. */
    @Nullable
    static List<MusicApi.Shelf> read(Context context, String browseId, @Nullable String params) {
        File file = file(context, browseId, params);
        if (!file.isFile()) return null;
        try {
            return fromJson(json(file).getJSONArray("shelves"));
        } catch (Exception e) {
            Log.w(TAG, browseId + " not read: " + e);
            return null;
        }
    }

    static void forget(Context context, String browseId) {
        file(context, browseId, null).delete();
    }

    private static JSONObject json(File file) throws IOException, JSONException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream((int) file.length());
        try (FileInputStream in = new FileInputStream(file)) { // Files.readAllBytes needs Android 8
            byte[] buffer = new byte[16 * 1024];
            for (int n; (n = in.read(buffer)) > 0; ) bytes.write(buffer, 0, n);
        }
        return new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
    }

    /** This account's kept playlists. Reads the files changed since the last time: off the main thread. */
    static List<Playlist> playlists(Context context) {
        List<Playlist> out = new ArrayList<>();
        String mine = account(context) + ".VL";
        File[] files = dir(context).listFiles((dir, name) -> name.startsWith(mine) && !name.endsWith(".part"));
        if (files == null) return out;
        for (File file : files) {
            String key = file.getName() + "@" + file.lastModified();
            Playlist playlist = READ.get(key);
            if (playlist == null) {
                try {
                    JSONObject json = json(file);
                    playlist = new Playlist();
                    playlist.browseId = json.getString("id");
                    for (MusicApi.Shelf shelf : fromJson(json.getJSONArray("shelves"))) {
                        for (MusicApi.Item item : shelf.items) {
                            if (shelf.header) {
                                playlist.title = item.title;
                                playlist.art = item.art;
                            } else if (item.videoId != null) {
                                playlist.songs.add(item.videoId);
                            }
                        }
                    }
                } catch (Exception e) {
                    continue;
                }
                READ.keySet().removeIf(old -> old.startsWith(file.getName() + "@"));
                READ.put(key, playlist);
            }
            if (playlist.title != null) out.add(playlist);
        }
        return out;
    }

    /** The Library's playlists and albums not kept lately, fetched one by one in the background, on Wi-Fi only. */
    static void fetchAhead(Context context, List<MusicApi.Item> cards) {
        Context app = context.getApplicationContext();
        List<String> ids = new ArrayList<>();
        for (MusicApi.Item card : cards) {
            String id = card.browseId;
            if (id != null && (id.startsWith("VL") || id.startsWith("MPRE")) && !fresh(app, id) && !ids.contains(id)) ids.add(id);
        }
        if (ids.isEmpty() || sAhead) return;
        sAhead = true;
        WORKER.execute(() -> {
            try {
                android.net.ConnectivityManager net = app.getSystemService(android.net.ConnectivityManager.class);
                for (String id : ids.subList(0, Math.min(AHEAD, ids.size()))) {
                    if (net == null || net.isActiveNetworkMetered()) return;
                    try {
                        MusicApi.fetch(app, id, null); // to the file only: thirty playlists in memory are too many (#699)
                    } catch (MusicApi.HttpError | MusicApi.Partial e) { // this one is refused: the rest may not be
                        Log.w(TAG, id + ": " + e);
                    }
                }
            } catch (Exception e) { // the network went: the next Library load goes on
                Log.w(TAG, "library not fetched ahead: " + e);
            } finally {
                sAhead = false;
            }
        });
    }

    // ------------------------------------------------------------------------------ files
    // Every plain field by its name (R8 is off): one added to Item or Shelf later is kept too.

    static JSONArray toJson(List<MusicApi.Shelf> shelves) throws Exception {
        JSONArray out = new JSONArray();
        for (MusicApi.Shelf shelf : shelves) {
            JSONArray items = new JSONArray();
            for (MusicApi.Item item : shelf.items) items.put(write(item));
            out.put(write(shelf).put("items", items));
        }
        return out;
    }

    static List<MusicApi.Shelf> fromJson(JSONArray json) throws Exception {
        List<MusicApi.Shelf> out = new ArrayList<>();
        for (int i = 0; i < json.length(); i++) {
            MusicApi.Shelf shelf = new MusicApi.Shelf();
            read(json.getJSONObject(i), shelf);
            JSONArray items = json.getJSONObject(i).getJSONArray("items");
            for (int j = 0; j < items.length(); j++) {
                MusicApi.Item item = new MusicApi.Item();
                read(items.getJSONObject(j), item);
                shelf.items.add(item);
            }
            out.add(shelf);
        }
        return out;
    }

    private static boolean plain(Field field) {
        Class<?> type = field.getType();
        return !Modifier.isStatic(field.getModifiers()) && !field.isSynthetic()
                && !"icon".equals(field.getName()) // a drawable's number: another one in the next build
                && (type == String.class || type == int.class || type == boolean.class);
    }

    private static JSONObject write(Object from) throws Exception {
        JSONObject out = new JSONObject();
        for (Field field : from.getClass().getDeclaredFields()) {
            if (!plain(field)) continue;
            Object value = field.get(from);
            if (value != null && !Integer.valueOf(0).equals(value) && !Boolean.FALSE.equals(value)) out.put(field.getName(), value);
        }
        return out;
    }

    private static void read(JSONObject from, Object to) throws Exception {
        for (Field field : to.getClass().getDeclaredFields()) {
            if (!plain(field) || !from.has(field.getName())) continue;
            if (field.getType() == int.class) field.setInt(to, from.getInt(field.getName()));
            else if (field.getType() == boolean.class) field.setBoolean(to, from.getBoolean(field.getName()));
            else field.set(to, from.getString(field.getName()));
        }
    }
}
