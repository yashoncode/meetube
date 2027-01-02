package com.newtube.mobile.ui.meetune;

import android.app.Activity;
import android.content.Context;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.liskovsoft.smartyoutubetv2.tv.R;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Playlists from other music services, without an account there: a public Spotify, Apple Music or
 * Deezer playlist by its link, and any other service's by a file (the CSV, M3U or text that
 * TuneMyMusic, Soundiiz or Exportify save). MeeTuneLibrary finds the songs on YouTube Music.
 */
final class MeeTuneTransfer {
    /** A playlist read: {@code id} is where it came from, so importing it again adds to the same one. */
    static final class Source {
        final String id;
        final String name;
        final List<MeeTuneSpotify.Track> tracks = new ArrayList<>();

        Source(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    private static final OkHttpClient CLIENT = new OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build();
    private static final Pattern SPOTIFY = Pattern.compile("https?://open\\.spotify\\.com/(?:intl-[a-z-]+/)?(?:embed/)?playlist/([A-Za-z0-9]+)");
    private static final Pattern APPLE = Pattern.compile("https?://music\\.apple\\.com/([a-z]{2})/playlist/(?:[^/?#\\s]+/)?(pl\\.[A-Za-z0-9-]+)");
    private static final Pattern DEEZER = Pattern.compile("https?://(?:www\\.)?deezer\\.com/(?:[a-z]{2}/)?playlist/(\\d+)");
    /** The links those apps' Share gives, which lead to the ones above. */
    private static final Pattern SHORT = Pattern.compile("https?://(?:link\\.deezer\\.com|deezer\\.page\\.link|spotify\\.link)/[A-Za-z0-9/_-]+");
    private static final Pattern SPOTIFY_DATA = Pattern.compile("<script id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>", Pattern.DOTALL);
    /** ponytail: a longer playlist stops here; each song is a search of its own. */
    private static final int MAX_TRACKS = 5_000;

    private MeeTuneTransfer() {
    }

    // ------------------------------------------------------------------------------ links

    static void askLink(Activity a) {
        MeeTuneLibrary.askText(a, a.getString(R.string.meetune_transfer_link), a.getString(R.string.meetune_transfer_link_hint),
                null, R.string.meetune_import_action, link -> {
            if (!isLink(link)) {
                Toast.makeText(a, R.string.meetune_transfer_bad_link, Toast.LENGTH_LONG).show();
                return;
            }
            Toast.makeText(a, R.string.meetune_transfer_loading, Toast.LENGTH_SHORT).show();
            MeeTune.run(a, () -> read(a.getApplicationContext(), link), (list, error) -> {
                if (list == null || list.tracks.isEmpty()) {
                    Toast.makeText(a, R.string.meetune_transfer_failed, Toast.LENGTH_LONG).show();
                    return;
                }
                MeeTuneLibrary.importAll(a, java.util.Collections.singletonList(list));
                Toast.makeText(a, a.getResources().getQuantityString(R.plurals.meetune_spotify_importing, 1, 1),
                        Toast.LENGTH_LONG).show();
            });
        });
    }

    @VisibleForTesting
    static boolean isLink(String text) {
        for (Pattern p : new Pattern[] {SPOTIFY, APPLE, DEEZER, SHORT}) if (p.matcher(text).find()) return true;
        return false;
    }

    /** The playlist behind {@code text} (a link, or a Share's words with one in them). Blocking. */
    private static Source read(Context app, String text) throws Exception {
        Matcher m = SHORT.matcher(text);
        if (m.find()) text = landing(m.group());
        if ((m = SPOTIFY.matcher(text)).find()) return spotify(app, m.group(1));
        if ((m = APPLE.matcher(text)).find()) return apple(m.group(1), m.group(2));
        if ((m = DEEZER.matcher(text)).find()) return deezer(m.group(1));
        throw new IOException("no playlist there");
    }

    /** Where a short link leads. */
    private static String landing(String link) throws IOException {
        try (Response response = CLIENT.newCall(new Request.Builder().url(link).build()).execute()) {
            String url = response.request().url().toString();
            if (isLink(url) && !SHORT.matcher(url).find()) return url;
            return response.body() != null ? response.peekBody(512 * 1024).string() : ""; // a page that goes on by script
        }
    }

    private static String get(String url, @Nullable String appleToken) throws IOException {
        Request.Builder request = new Request.Builder().url(url).header("User-Agent", "Mozilla/5.0");
        if (appleToken != null) request.header("Authorization", "Bearer " + appleToken).header("Origin", "https://music.apple.com");
        try (Response response = CLIENT.newCall(request.build()).execute()) {
            if (!response.isSuccessful() || response.body() == null) throw new IOException("HTTP " + response.code());
            return response.body().string();
        }
    }

    /** Signed in to Spotify: the whole list, by its own queries. Else what its embedded player lists. */
    private static Source spotify(Context app, String id) throws Exception {
        Matcher page = SPOTIFY_DATA.matcher(get("https://open.spotify.com/embed/playlist/" + id, null));
        if (!page.find()) throw new IOException("no playlist in Spotify's page");
        JSONObject entity = new JSONObject(page.group(1)).getJSONObject("props").getJSONObject("pageProps")
                .getJSONObject("state").getJSONObject("data").getJSONObject("entity");
        Source out = new Source(id, entity.optString("name", "Spotify")); // the signed-in import's id: one playlist for both
        if (MeeTuneSpotify.signedIn()) {
            try {
                out.tracks.addAll(MeeTuneSpotify.tracks(app, id));
            } catch (Exception e) {
                android.util.Log.w("MeeTuneTransfer", "signed-in Spotify list failed: " + e);
            }
            if (!out.tracks.isEmpty()) return out;
        }
        JSONArray list = entity.optJSONArray("trackList");
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject t = list.getJSONObject(i);
            add(out.tracks, t.optString("title"), t.optString("subtitle").replace('\u00a0', ' '), t.optLong("duration"));
        }
        return out;
    }

    private static Source apple(String country, String id) throws Exception {
        String token = MeeTuneCanvas.appleToken();
        if (token == null) throw new IOException("no Apple Music token");
        String host = "https://amp-api.music.apple.com";
        JSONObject list = new JSONObject(get(host + "/v1/catalog/" + country + "/playlists/" + id + "?include=tracks", token))
                .getJSONArray("data").getJSONObject(0);
        Source out = new Source("apple:" + id, list.getJSONObject("attributes").optString("name", "Apple Music"));
        JSONObject page = list.getJSONObject("relationships").getJSONObject("tracks");
        while (true) {
            JSONArray songs = page.optJSONArray("data");
            for (int i = 0; songs != null && i < songs.length(); i++) {
                JSONObject t = songs.getJSONObject(i).optJSONObject("attributes");
                if (t != null) add(out.tracks, t.optString("name"), t.optString("artistName"), t.optLong("durationInMillis"));
            }
            String next = page.optString("next");
            if (!next.startsWith("/v1/catalog/") || out.tracks.size() >= MAX_TRACKS) return out;
            page = new JSONObject(get(host + next, token));
        }
    }

    private static Source deezer(String id) throws Exception {
        String url = "https://api.deezer.com/playlist/" + id;
        Source out = new Source("deezer:" + id, new JSONObject(get(url, null)).getString("title"));
        for (int at = 0; at < MAX_TRACKS; at += 100) {
            JSONObject page = new JSONObject(get(url + "/tracks?limit=100&index=" + at, null));
            JSONArray songs = page.optJSONArray("data");
            for (int i = 0; songs != null && i < songs.length(); i++) {
                JSONObject t = songs.getJSONObject(i);
                JSONObject artist = t.optJSONObject("artist");
                add(out.tracks, t.optString("title"), artist != null ? artist.optString("name") : "", t.optLong("duration") * 1000);
            }
            if (page.optString("next").isEmpty()) break;
        }
        return out;
    }

    // ------------------------------------------------------------------------------ files

    private static final List<String> TITLE = Arrays.asList("track name", "title", "track title", "song", "song name", "track", "name");
    private static final List<String> ARTIST = Arrays.asList("artist name(s)", "artist name", "artist", "artists", "artist(s)");
    private static final List<String> LIST = Arrays.asList("playlist name", "playlist");
    private static final List<String> LENGTH = Arrays.asList("track duration (ms)", "duration (ms)", "duration_ms", "duration", "time", "length");

    /** The file's words, in the encoding its first bytes say (UTF-8 when they don't). */
    static String text(byte[] file) {
        Charset charset = StandardCharsets.UTF_8;
        if (file.length > 1 && (file[0] & 0xff) == 0xff && (file[1] & 0xff) == 0xfe) charset = StandardCharsets.UTF_16LE;
        if (file.length > 1 && (file[0] & 0xff) == 0xfe && (file[1] & 0xff) == 0xff) charset = StandardCharsets.UTF_16BE;
        String text = new String(file, charset);
        return text.startsWith("\ufeff") ? text.substring(1) : text;
    }

    /**
     * The playlists in a song file, empty when it is none: a table with a header row (commas, semicolons
     * or tabs; its playlist column splits it), an M3U, or plain "Artist - Title" lines.
     */
    static List<Source> parse(String text, String name) {
        if (text.indexOf('\0') >= 0) return new ArrayList<>(); // not text at all
        String first = text.split("\\R", 2)[0];
        for (char separator : new char[] {',', ';', '\t'}) {
            List<String> header = new ArrayList<>();
            for (String cell : rows(first, separator).isEmpty() ? new ArrayList<String>() : rows(first, separator).get(0)) {
                header.add(cell.trim().toLowerCase(Locale.ROOT));
            }
            int title = column(header, TITLE), artist = column(header, ARTIST);
            if (title < 0 || artist < 0) continue;
            return table(rows(text, separator), title, artist, column(header, LIST), column(header, LENGTH), header, name);
        }
        Source out = new Source("file:" + name, name);
        boolean m3u = text.startsWith("#EXTM3U") || text.contains("#EXTINF:");
        for (String line : text.split("\\R")) {
            line = line.trim();
            long ms = 0;
            if (m3u) {
                Matcher info = Pattern.compile("#EXTINF:\\s*(-?\\d+)[^,]*,(.*)").matcher(line);
                if (!info.matches()) continue;
                ms = Math.max(0, Long.parseLong(info.group(1).length() > 9 ? "0" : info.group(1)) * 1000);
                line = info.group(2).trim();
            }
            String[] sides = line.split("\\s+[-\u2013\u2014]\\s+", 2);
            if (sides.length < 2 || line.length() > 300) continue;
            MeeTuneSpotify.Track t = add(out.tracks, sides[1], sides[0].replaceFirst("^\\d+[.)]\\s+", ""), ms);
            if (t != null) t.loose = true;
        }
        return out.tracks.isEmpty() ? new ArrayList<>() : new ArrayList<>(java.util.Collections.singletonList(out));
    }

    private static List<Source> table(List<List<String>> rows, int title, int artist, int list, int length,
                                      List<String> header, String name) {
        Map<String, Source> lists = new LinkedHashMap<>();
        boolean ms = length >= 0 && header.get(length).contains("ms");
        for (List<String> row : rows.subList(1, rows.size())) {
            String in = cell(row, list).isEmpty() ? name : cell(row, list);
            Source out = lists.get(in);
            if (out == null) lists.put(in, out = new Source("file:" + in, in));
            if (out.tracks.size() < MAX_TRACKS) add(out.tracks, cell(row, title), cell(row, artist), duration(cell(row, length), ms));
        }
        lists.values().removeIf(l -> l.tracks.isEmpty());
        return new ArrayList<>(lists.values());
    }

    private static int column(List<String> header, List<String> names) {
        for (String n : names) if (header.contains(n)) return header.indexOf(n);
        return -1;
    }

    private static String cell(List<String> row, int at) {
        return at >= 0 && at < row.size() ? row.get(at).trim() : "";
    }

    /** "215000" (ms), "215" (s) or "3:35", in ms; 0 when it says nothing. */
    private static long duration(String text, boolean ms) {
        if (text.matches("\\d{1,9}")) {
            long n = Long.parseLong(text);
            return ms || n > 20_000 ? n : n * 1000; // over five hours of seconds: they are ms
        }
        return text.matches("\\d{1,2}(:\\d{2}){1,2}") ? MeeTuneCanvas.durationMs(text) : 0;
    }

    /** CSV's rows: a quoted cell may hold separators, line ends and "" for a quote. */
    private static List<List<String>> rows(String text, char separator) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i <= text.length(); i++) {
            char c = i < text.length() ? text.charAt(i) : '\n';
            if (quoted && i < text.length()) {
                if (c != '"') cell.append(c);
                else if (i + 1 < text.length() && text.charAt(i + 1) == '"') cell.append(text.charAt(++i));
                else quoted = false;
            } else if (c == '"' && cell.length() == 0) {
                quoted = true;
            } else if (c == separator || c == '\n') {
                row.add(cell.toString());
                cell.setLength(0);
                if (c == '\n') {
                    if (row.size() > 1 || !row.get(0).trim().isEmpty()) rows.add(row);
                    row = new ArrayList<>();
                }
            } else if (c != '\r') {
                cell.append(c);
            }
        }
        return rows;
    }

    @Nullable
    private static MeeTuneSpotify.Track add(List<MeeTuneSpotify.Track> to, String title, String artists, long durationMs) {
        if (title.trim().isEmpty()) return null;
        MeeTuneSpotify.Track track = new MeeTuneSpotify.Track(title.trim());
        for (String artist : artists.split("[,;]")) if (!artist.trim().isEmpty()) track.artists.add(artist.trim());
        track.durationMs = durationMs;
        to.add(track);
        return track;
    }
}
