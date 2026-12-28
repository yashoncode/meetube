package com.newtube.mobile.player;

import android.net.Uri;
import android.util.Base64;

import androidx.annotation.Nullable;
import androidx.media3.common.Format;
import androidx.media3.exoplayer.hls.playlist.DefaultHlsPlaylistParserFactory;
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParserFactory;
import androidx.media3.exoplayer.upstream.ParsingLoadable;

import com.google.common.io.ByteStreams;
import com.liskovsoft.smartyoutubetv2.common.misc.NetPath;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * MEETUBE(#747): YouTube's HLS for a dubbed video has the sound inside the picture, so its list repeats
 * every size once per language. media3 took them all for qualities of one video: each quality change
 * could change the voice (1080p's highest bitrate was Turkish). Only one language's streams stay.
 */
final class HlsOneVoice implements HlsPlaylistParserFactory {
    private static final String STREAM = "#EXT-X-STREAM-INF:";
    private static final Pattern VOICE = Pattern.compile("YT-EXT-AUDIO-CONTENT-ID=\"([^\"]*)\"");
    private static final Pattern XTAGS = Pattern.compile("YT-EXT-XTAGS=\"([^\"]*)\"");

    private final HlsPlaylistParserFactory mStock = new DefaultHlsPlaylistParserFactory();
    @Nullable
    private final String mPicked;
    private final List<String> mPreferred;
    private final boolean mAutoDubs;

    HlsOneVoice(@Nullable String picked, List<String> preferred, boolean autoDubs) {
        mPicked = picked;
        mPreferred = preferred;
        mAutoDubs = autoDubs;
    }

    @Override
    public ParsingLoadable.Parser<HlsPlaylist> createPlaylistParser() {
        ParsingLoadable.Parser<HlsPlaylist> stock = mStock.createPlaylistParser();
        return (Uri uri, java.io.InputStream in) -> {
            String list = new String(ByteStreams.toByteArray(in), StandardCharsets.UTF_8);
            return stock.parse(uri, new ByteArrayInputStream(
                    keepOne(list, mPicked, mPreferred, mAutoDubs).getBytes(StandardCharsets.UTF_8)));
        };
    }

    @Override
    public ParsingLoadable.Parser<HlsPlaylist> createPlaylistParser(HlsMultivariantPlaylist all,
            @Nullable HlsMediaPlaylist previous) {
        return mStock.createPlaylistParser(all, previous);
    }

    /**
     * {@code list} with the streams of one voice: the {@code picked} language, else the most wanted of
     * {@code preferred}, else the original (Media3TrackAdapter's rules). Unchanged with one voice.
     */
    static String keepOne(String list, @Nullable String picked, List<String> preferred, boolean autoDubs) {
        String[] lines = list.split("\r?\n");
        Map<String, String> voices = new LinkedHashMap<>(); // "tr.3" -> "tr (dubbed)"; "": the untagged original
        for (String line : lines) {
            if (line.startsWith(STREAM)) {
                if (line.contains(",AUDIO=\"")) {
                    return list; // the sound is a track of its own there: the track selection picks it
                }
                voices.put(find(VOICE, line), label(line));
            }
        }
        if (voices.size() < 2) {
            return list;
        }

        String keep = null;
        int bestRank = Integer.MAX_VALUE;
        int bestKind = Integer.MAX_VALUE;
        for (Map.Entry<String, String> voice : voices.entrySet()) {
            String label = voice.getValue();
            int kind = Media3TrackAdapter.audioKind(label, new Format.Builder().setLabel(label).build());
            int rank = Media3TrackAdapter.languageRank(preferred, label);
            if (Media3TrackAdapter.audioLanguageEquals(picked, label)) {
                rank = -1;
            } else if (rank < 0 || (kind == Media3TrackAdapter.KIND_AUTO_DUB && !autoDubs)) {
                if (kind != Media3TrackAdapter.KIND_ORIGINAL) continue;
                rank = Integer.MAX_VALUE - 1;
            }
            if (kind >= 0 && (rank < bestRank || (rank == bestRank && kind < bestKind))) {
                keep = voice.getKey();
                bestRank = rank;
                bestKind = kind;
            }
        }
        if (keep == null) {
            return list;
        }

        StringBuilder kept = new StringBuilder(list.length());
        boolean skip = false; // a stream's address is on the line after its tag
        for (String line : lines) {
            if (line.startsWith(STREAM)) {
                skip = !find(VOICE, line).equals(keep);
            }
            if (!skip) {
                kept.append(line).append('\n');
            } else if (!line.startsWith("#")) {
                skip = false;
            }
        }
        NetPath.log("hls-voice kept=" + voices.get(keep) + " of=" + voices.size());
        return kept.toString();
    }

    /** "tr (dubbed)", "en (original)", as the other routes name a voice. */
    private static String label(String line) {
        String voice = find(VOICE, line);
        if (voice.isEmpty()) {
            return "(original)";
        }
        String tags;
        try {
            tags = new String(Base64.decode(find(XTAGS, line), Base64.URL_SAFE), StandardCharsets.ISO_8859_1);
        } catch (IllegalArgumentException e) {
            tags = "";
        }
        String kind = tags.contains("original") ? "original" : tags.contains("dubbed-auto") ? "dubbed-auto"
                : tags.contains("dubbed") ? "dubbed" : "other";
        int dot = voice.lastIndexOf('.');
        return (dot > 0 ? voice.substring(0, dot) : voice) + " (" + kind + ")";
    }

    private static String find(Pattern pattern, String line) {
        Matcher matcher = pattern.matcher(line);
        return matcher.find() ? matcher.group(1) : "";
    }
}
