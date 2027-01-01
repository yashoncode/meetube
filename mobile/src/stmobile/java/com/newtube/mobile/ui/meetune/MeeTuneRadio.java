package com.newtube.mobile.ui.meetune;

import android.content.Context;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * MEETUNE(recommendations): what plays next and what Home and Discover suggest, the way LastWave does it. A radio
 * keeps YouTube Music's own order and goes on with the mix's next page, not the same mix again; a suggestion is
 * about the song, not the account, and one several of the listener's songs lead to comes first.
 */
final class MeeTuneRadio {
    /** Songs not heard lately that an answer should add, or the next source is asked as well. */
    private static final int ENOUGH = 10;
    private static final int STEPS = 4;
    /** Discover's songs at a time: the next ones start from the song then on the screen. */
    private static final int DISCOVER = 25;

    private MeeTuneRadio() {
    }

    /** A song whatever its id: its video, its re-upload and "(Remastered)" are all the same one. */
    static String key(@Nullable String title, @Nullable String artist) {
        String name = MeeTuneCanvas.normal(title);
        if (name.isEmpty()) name = String.valueOf(title); // all in brackets, or only signs
        return name + "|" + MeeTuneCanvas.normal(artist);
    }

    static String key(MusicApi.Item item) {
        return key(item.title, MeeTune.by(item));
    }

    /** YouTube Music's own mixes ("RD..."), not an album or playlist the listener picked. */
    static boolean isMix(@Nullable String playlistId) {
        return playlistId == null || playlistId.startsWith("RD");
    }

    /**
     * The songs not in {@code known} (ids and {@link #key}s) in their order, each once; they join it. A song's
     * video comes right after it in an answer and stays with it: the player may play either.
     */
    static List<MusicApi.Item> fresh(List<MusicApi.Item> songs, Set<String> known) {
        List<MusicApi.Item> out = new ArrayList<>();
        String kept = null;
        for (MusicApi.Item song : songs) {
            String key = key(song);
            if (key.equals(kept)) {
                if (known.add(song.videoId)) out.add(song);
                continue;
            }
            kept = null;
            if (known.contains(song.videoId) || !known.add(key)) continue;
            known.add(song.videoId);
            kept = key;
            out.add(song);
        }
        return out;
    }

    /** Where a radio stands: its songs, and how it goes on. */
    static final class More {
        final List<MusicApi.Item> songs = new ArrayList<>();
        @Nullable String token;
        @Nullable String automix;
        @Nullable String playlistId;
    }

    /**
     * More songs for a radio that runs low: the next page of its mix, else the mix YouTube Music would go on with,
     * else the radio of its last song. Asking for the same mix again brought three in four songs back; at an album's
     * end it brought the album.
     *
     * @param batch its songs' ids so far
     * @param known ids and keys not to bring: the batch, played lately, skipped
     * @param used  the mixes this radio has asked for already; what is asked here joins it
     * Without a network it comes back with the songs it has, to go on from the same place.
     */
    static More more(Context context, @Nullable String token, @Nullable String automix, @Nullable String playlistId,
                     List<String> batch, Set<String> known, Set<String> used) {
        More more = new More();
        more.token = token;
        more.automix = automix;
        more.playlistId = playlistId;
        List<MusicApi.Item> heard = new ArrayList<>(); // all there is, should nothing be new
        for (int step = 0; step < STEPS && more.songs.size() < ENOUGH; step++) {
            MusicApi.Queue page;
            String next = more.token, mix = null;
            try {
                if (next != null) {
                    more.token = null;
                    page = MusicApi.queueMore(context, next, more.playlistId);
                } else {
                    mix = more.automix != null && used.add(more.automix) ? more.automix : null;
                    String seed = null;
                    if (mix == null) {
                        seed = seed(more.songs, batch, used);
                        if (seed == null) break;
                        mix = "RDAMVM" + seed;
                        used.add(mix);
                    }
                    more.playlistId = mix;
                    page = MusicApi.queue(context, seed, mix, false);
                }
            } catch (MusicApi.HttpError e) { // an old page or a mix that is gone: the next source
                android.util.Log.w("MeeTune", "Radio step " + step + ": " + e.getMessage());
                continue;
            } catch (Exception e) {
                android.util.Log.w("MeeTune", "Radio step " + step + ": " + e);
                more.token = next;
                used.remove(mix);
                break;
            }
            more.token = page.token;
            more.automix = page.automix;
            heard.addAll(page.songs);
            more.songs.addAll(fresh(page.songs, known));
        }
        if (more.songs.isEmpty()) more.songs.addAll(fresh(heard, new HashSet<>(batch)));
        return more;
    }

    /** The radio's last song whose own radio was not asked yet, the newest songs first. */
    @Nullable
    private static String seed(List<MusicApi.Item> songs, List<String> batch, Set<String> used) {
        for (int i = songs.size() - 1; i >= 0; i--) {
            if (!used.contains("RDAMVM" + songs.get(i).videoId)) return songs.get(i).videoId;
        }
        for (int i = batch.size() - 1; i >= 0; i--) {
            if (!MeeTuneLocal.is(batch.get(i)) && !used.contains("RDAMVM" + batch.get(i))) return batch.get(i);
        }
        return null;
    }

    // ------------------------------------------------------------------ Home's rows and Discover

    /** The songs YouTube Music puts with {@code seed}, asked without the account: about the song, not the listener. */
    private static List<MusicApi.Item> around(Context context, MusicApi.Item seed) throws Exception {
        return MusicApi.queue(context, seed.videoId, "RDAMVM" + seed.videoId, true).songs;
    }

    /** A Home row: songs like {@code seed}, none in {@code known}, and no row of one artist. */
    static List<MusicApi.Item> similar(Context context, MusicApi.Item seed, Set<String> known, int count) throws Exception {
        List<MusicApi.Item> around = around(context, seed);
        synchronized (known) { // the rows are made side by side: what this one shows, the others leave out
            List<MusicApi.Item> songs = capped(seed, fresh(around, new HashSet<>(known)), count);
            fresh(songs, known);
            return songs;
        }
    }

    /** {@code songs} without {@code seed} itself, its edits and covers; one more by its artist, two by any other, more only when that is too few. */
    static List<MusicApi.Item> capped(MusicApi.Item seed, List<MusicApi.Item> songs, int count) {
        String name = MeeTuneCanvas.normal(MeeTune.songName(String.valueOf(seed.title)));
        String own = artist(seed);
        List<MusicApi.Item> left = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (MusicApi.Item song : songs) {
            String title = MeeTuneCanvas.normal(MeeTune.songName(String.valueOf(song.title)));
            if (!name.isEmpty() && (title.equals(name) || name.length() >= 10 && MeeTuneCanvas.words(title, name))) continue;
            if (title.isEmpty() || names.add(title)) left.add(song);
        }
        List<MusicApi.Item> out = new ArrayList<>();
        Map<String, Integer> by = new HashMap<>();
        for (int spare = 0; spare < 3 && out.size() < count; spare++) { // the last time round anything goes
            for (MusicApi.Item song : new ArrayList<>(left)) {
                if (out.size() == count) break;
                String artist = artist(song);
                int had = by.containsKey(artist) ? by.get(artist) : 0;
                if (spare < 2 && had >= (artist.equals(own) ? 1 : 2) + spare) continue;
                by.put(artist, had + 1);
                out.add(song);
                left.remove(song);
            }
        }
        return out;
    }

    private static String artist(MusicApi.Item item) {
        return MeeTuneCanvas.normal(MeeTune.by(item));
    }

    /** How much the listener plays each artist, 0..1: every song in History counts, a late one more. */
    static Map<String, Float> taste(List<MusicApi.Item> history) {
        Map<String, Float> taste = new LinkedHashMap<>();
        float most = 0;
        for (int i = 0; i < history.size(); i++) {
            String artist = artist(history.get(i));
            if (artist.isEmpty()) continue;
            Float had = taste.get(artist);
            float now = (had != null ? had : 0) + 1.3f / (1 + i / 14f);
            taste.put(artist, now);
            most = Math.max(most, now);
        }
        for (Map.Entry<String, Float> entry : taste.entrySet()) entry.setValue(entry.getValue() / most);
        return taste;
    }

    /** Discover's starting songs and their weight: two played lately, then one each of the artists played most. */
    static Map<MusicApi.Item, Float> seeds(List<MusicApi.Item> history, Map<String, Float> taste, Random random) {
        Map<MusicApi.Item, Float> seeds = new LinkedHashMap<>();
        List<MusicApi.Item> songs = new ArrayList<>();
        for (MusicApi.Item song : history) if (song.title != null && !MeeTuneLocal.is(song.videoId)) songs.add(song);
        List<MusicApi.Item> late = new ArrayList<>(songs.subList(0, Math.min(10, songs.size())));
        Collections.shuffle(late, random); // each visit starts elsewhere
        Set<String> artists = new HashSet<>();
        for (MusicApi.Item song : late) if (seeds.size() < 2 && artists.add(artist(song))) seeds.put(song, 100f);
        List<String> top = new ArrayList<>(taste.keySet());
        Collections.sort(top, (a, b) -> Float.compare(taste.get(b), taste.get(a)));
        Collections.shuffle(songs, random);
        for (String artist : top.subList(0, Math.min(6, top.size()))) {
            if (seeds.size() >= 4 || artists.contains(artist)) continue;
            for (MusicApi.Item song : songs) {
                if (!artist(song).equals(artist)) continue;
                artists.add(artist);
                seeds.put(song, 62 + 20 * taste.get(artist));
                break;
            }
        }
        return seeds;
    }

    /**
     * Each list of songs under the weight of the song it came from, as one: a song is as good as its best source,
     * better when more lead to it and when its artist is one the listener plays, with a little luck. Two an artist.
     */
    static List<MusicApi.Item> blend(Map<List<MusicApi.Item>, Float> lists, Map<String, Float> taste, Set<String> known,
                                     Random random) {
        Map<String, MusicApi.Item> songs = new LinkedHashMap<>();
        Map<String, Float> best = new HashMap<>();
        Map<String, Integer> sources = new HashMap<>();
        for (Map.Entry<List<MusicApi.Item>, Float> list : lists.entrySet()) {
            int at = 0;
            Set<String> here = new HashSet<>();
            for (MusicApi.Item song : fresh(list.getKey(), new HashSet<>(known))) {
                String key = key(song);
                if (!here.add(key)) continue; // its video
                if (!songs.containsKey(key)) songs.put(key, song);
                // ponytail: half a point a place, so a mix's first songs (the closest ones) lead its fiftieth
                float weight = list.getValue() - 0.5f * at++;
                best.put(key, Math.max(weight, best.containsKey(key) ? best.get(key) : 0));
                sources.put(key, (sources.containsKey(key) ? sources.get(key) : 0) + 1);
            }
        }
        Map<String, Float> score = new HashMap<>();
        for (Map.Entry<String, MusicApi.Item> song : songs.entrySet()) {
            Float liked = taste.get(artist(song.getValue()));
            score.put(song.getKey(), best.get(song.getKey()) + Math.min(24, 8 * (sources.get(song.getKey()) - 1))
                    + (liked != null ? 26 * liked : 0) + 6 * random.nextFloat());
        }
        List<String> order = new ArrayList<>(songs.keySet());
        Collections.sort(order, (a, b) -> Float.compare(score.get(b), score.get(a)));
        List<MusicApi.Item> out = new ArrayList<>();
        Map<String, Integer> by = new HashMap<>();
        for (String key : order) {
            String artist = artist(songs.get(key));
            int had = by.containsKey(artist) ? by.get(artist) : 0;
            if (had >= 2) continue;
            by.put(artist, had + 1);
            out.add(songs.get(key));
        }
        return out;
    }

    /** Discover's next songs: around {@code seed} (the song on the screen) when given, and around the listener's own. Blocking. */
    static List<MusicApi.Item> discover(Context context, List<MusicApi.Item> history, @Nullable MusicApi.Item seed,
                                        Collection<String> known) throws Exception {
        Random random = new Random();
        Map<String, Float> taste = taste(history);
        Map<MusicApi.Item, Float> seeds = seeds(history, taste, random);
        if (seed != null) seeds.put(seed, seeds.isEmpty() ? 100f : 80f);
        List<java.util.concurrent.Future<List<MusicApi.Item>>> asked = new ArrayList<>();
        for (MusicApi.Item from : seeds.keySet()) asked.add(MeeTune.extra(() -> around(context, from)));
        Map<List<MusicApi.Item>, Float> lists = new java.util.IdentityHashMap<>();
        int at = 0;
        Exception failed = null;
        for (float weight : seeds.values()) {
            try {
                lists.put(asked.get(at++).get(), weight);
            } catch (java.util.concurrent.ExecutionException e) { // the others still have songs
                failed = e;
            }
        }
        if (lists.isEmpty() && failed != null) throw failed;
        List<MusicApi.Item> songs = blend(lists, taste, new HashSet<>(known), random);
        return songs.size() > DISCOVER ? new ArrayList<>(songs.subList(0, DISCOVER)) : songs;
    }
}
