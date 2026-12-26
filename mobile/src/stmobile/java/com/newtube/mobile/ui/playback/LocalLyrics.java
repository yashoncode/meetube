package com.newtube.mobile.ui.playback;

import android.content.ContentUris;
import android.content.Context;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;

import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Metadata;
import androidx.media3.exoplayer.MetadataRetriever;
import androidx.media3.exoplayer.source.TrackGroupArray;
import androidx.media3.extractor.metadata.id3.BinaryFrame;
import androidx.media3.extractor.metadata.id3.TextInformationFrame;
import androidx.media3.extractor.metadata.vorbis.VorbisComment;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * MEETUNE(local music): the lyrics that come with a song on the phone, no network needed: the .lrc file
 * beside it, else the ones in its tags (ID3 SYLT and USLT, FLAC and Ogg comments, M4A), timed ones first.
 */
public final class LocalLyrics {
    private static final String PREFIX = "local:";
    private static final int MAX_LRC_BYTES = 1024 * 1024;

    private LocalLyrics() {
    }

    /** A song that is a file on the phone ({@code MeeTuneLocal}). */
    public static boolean is(@Nullable String videoId) {
        return videoId != null && videoId.startsWith(PREFIX);
    }

    private static Uri uri(String videoId) {
        return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                Long.parseLong(videoId.substring(PREFIX.length())));
    }

    /** The file's length in seconds, 0 when unknown. Off the main thread. */
    static int seconds(Context context, String videoId) {
        String ms = column(context, videoId, MediaStore.Audio.Media.DURATION);
        return ms != null ? (int) (Long.parseLong(ms) / 1000) : 0;
    }

    @Nullable
    private static String column(Context context, String videoId, String column) {
        try (Cursor c = context.getContentResolver().query(uri(videoId), new String[]{column}, null, null, null)) {
            return c != null && c.moveToFirst() ? c.getString(0) : null;
        } catch (RuntimeException e) {
            return null; // gone, or no permission
        }
    }

    /** The song's own lyrics, or null. Off the main thread. */
    @Nullable
    static Lyrics read(Context context, String videoId, String title, String artist) {
        String lrc = sidecar(context, column(context, videoId, MediaStore.Audio.Media.DATA));
        Lyrics best = lrc != null ? parse(lrc, title, artist, ".lrc file") : null;
        if (best != null && best.times != null) return best;
        for (String text : embedded(context, uri(videoId))) {
            Lyrics lyrics = parse(text, title, artist, "Song file");
            if (lyrics != null && (best == null || lyrics.times != null)) best = lyrics;
            if (best != null && best.times != null) return best;
        }
        return best;
    }

    /** Timed when {@code text} is LRC, else its lines; null when it has no words. */
    @Nullable
    static Lyrics parse(String text, String title, String artist, String source) {
        String clean = text.replace("\uFEFF", "").replace("\0", "").replaceAll("\\r\\n?", "\n").trim();
        if (clean.isEmpty()) return null;
        Lyrics timed = Lyrics.parseLrc(clean, title, artist, source);
        return timed.lines.isEmpty() ? new Lyrics(title, artist, Arrays.asList(clean.split("\n")), null, source) : timed;
    }

    /**
     * The .lrc named like the song, beside it. Android 11+ hides such files from apps, so there it is read
     * through the folders the user let the app into (Phone music lyrics, a download folder).
     */
    @Nullable
    private static String sidecar(Context context, @Nullable String path) {
        int dot = path != null ? path.lastIndexOf('.') : -1;
        if (path == null || dot <= path.lastIndexOf('/')) return null;
        String lrc = path.substring(0, dot) + ".lrc";
        try (InputStream in = new FileInputStream(new File(lrc))) {
            return text(in);
        } catch (IOException | SecurityException ignored) {
            // none, or hidden
        }
        String id = documentId(lrc, Environment.getExternalStorageDirectory().getPath());
        if (id == null) return null;
        for (UriPermission folder : context.getContentResolver().getPersistedUriPermissions()) {
            Uri tree = folder.getUri();
            if (!folder.isReadPermission() || !"com.android.externalstorage.documents".equals(tree.getAuthority())) continue;
            try (InputStream in = context.getContentResolver().openInputStream(
                    DocumentsContract.buildDocumentUriUsingTree(tree, id))) {
                if (in != null) return text(in);
            } catch (Exception ignored) {
                // not in this folder
            }
        }
        return null;
    }


    /** What Android's file picker calls the file at {@code path}: "primary:Music/a.lrc", "1A2B-3C4D:Music/a.lrc" on a card. */
    @Nullable
    static String documentId(String path, String primary) {
        if (path.startsWith(primary + "/")) return "primary:" + path.substring(primary.length() + 1);
        String[] parts = path.split("/", 4); // "", "storage", the card, the rest
        return parts.length == 4 && "storage".equals(parts[1]) ? parts[2] + ":" + parts[3] : null;
    }

    private static String text(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n; out.size() < MAX_LRC_BYTES && (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        byte[] bytes = out.toByteArray();
        boolean utf16 = bytes.length > 1 && (bytes[0] == -1 && bytes[1] == -2 || bytes[0] == -2 && bytes[1] == -1);
        return new String(bytes, utf16 ? StandardCharsets.UTF_16 : StandardCharsets.UTF_8);
    }

    /** Every lyrics text in the file's tags, read by media3. */
    private static List<String> embedded(Context context, Uri song) {
        List<String> found = new ArrayList<>();
        try (MetadataRetriever retriever = new MetadataRetriever.Builder(context, MediaItem.fromUri(song)).build()) {
            TrackGroupArray groups = retriever.retrieveTrackGroups().get(5, TimeUnit.SECONDS);
            for (int g = 0; g < groups.length; g++) {
                for (int f = 0; f < groups.get(g).length; f++) {
                    Metadata tags = groups.get(g).getFormat(f).metadata;
                    for (int i = 0; tags != null && i < tags.length(); i++) {
                        String text = lyrics(tags.get(i));
                        if (text != null) found.add(text);
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            android.util.Log.w("LocalLyrics", "tags not read: " + e);
        }
        return found;
    }

    /** The lyrics in one tag, null when it holds none. */
    @Nullable
    static String lyrics(Metadata.Entry tag) {
        if (tag instanceof VorbisComment) {
            return isLyrics(((VorbisComment) tag).key) ? ((VorbisComment) tag).value : null;
        }
        if (tag instanceof TextInformationFrame) { // M4A's lyrics come as USLT, a tagger's own field as TXXX
            TextInformationFrame frame = (TextInformationFrame) tag;
            boolean ours = "USLT".equals(frame.id) || frame.description != null && isLyrics(frame.description);
            return ours && !frame.values.isEmpty() ? frame.values.get(0) : null;
        }
        if (tag instanceof BinaryFrame) {
            BinaryFrame frame = (BinaryFrame) tag;
            if ("USLT".equals(frame.id) || "ULT".equals(frame.id)) return uslt(frame.data);
            if ("SYLT".equals(frame.id) || "SLT".equals(frame.id)) return sylt(frame.data);
        }
        return null;
    }

    private static boolean isLyrics(String key) {
        String name = key.toUpperCase(Locale.ROOT).replaceAll("[ _-]", "");
        return name.equals("LYRICS") || name.equals("SYNCEDLYRICS") || name.equals("LYRICSSYNCED") || name.equals("UNSYNCEDLYRICS");
    }

    private static Charset charset(int encoding) {
        return encoding == 0 ? StandardCharsets.ISO_8859_1 : encoding == 1 ? StandardCharsets.UTF_16
                : encoding == 2 ? StandardCharsets.UTF_16BE : StandardCharsets.UTF_8;
    }

    /** Where the text from {@code from} ends: its zero (two in UTF-16), or the end of the data. */
    private static int end(byte[] data, int from, int encoding) {
        int width = encoding == 1 || encoding == 2 ? 2 : 1;
        int at = from;
        while (at + width <= data.length && (data[at] != 0 || width == 2 && data[at + 1] != 0)) at += width;
        return Math.min(at, data.length);
    }

    /** Encoding, language (3), a description, the words. */
    @Nullable
    private static String uslt(byte[] data) {
        if (data.length < 5) return null;
        int from = end(data, 4, data[0]) + (data[0] == 1 || data[0] == 2 ? 2 : 1);
        return from < data.length ? new String(data, from, data.length - from, charset(data[0])) : null;
    }

    /** Encoding, language (3), time unit, kind, a description, then each text with its time: as LRC. */
    @Nullable
    private static String sylt(byte[] data) {
        if (data.length < 7 || data[4] != 2) return null; // 2: in ms; the other unit counts MPEG frames
        int width = data[0] == 1 || data[0] == 2 ? 2 : 1;
        List<String> texts = new ArrayList<>();
        List<Long> times = new ArrayList<>();
        boolean syllables = false; // then a line feed starts each line
        for (int at = end(data, 6, data[0]) + width; at < data.length; ) {
            int end = end(data, at, data[0]);
            if (end + width + 4 > data.length) break;
            String text = new String(data, at, end - at, charset(data[0])).replace("\r", "");
            at = end + width;
            long ms = 0;
            for (int i = 0; i < 4; i++) ms = ms << 8 | data[at++] & 0xFF;
            syllables |= text.startsWith("\n") && !texts.isEmpty();
            texts.add(text);
            times.add(ms);
        }
        StringBuilder lrc = new StringBuilder();
        for (int i = 0; i < texts.size(); i++) {
            String text = texts.get(i);
            if (i == 0 || !syllables || text.startsWith("\n")) {
                long ms = times.get(i);
                lrc.append(String.format(Locale.ROOT, "\n[%02d:%02d.%03d]", ms / 60_000, ms / 1000 % 60, ms % 1000));
            }
            lrc.append(text.replace("\n", ""));
        }
        return lrc.length() > 0 ? lrc.toString() : null;
    }
}
