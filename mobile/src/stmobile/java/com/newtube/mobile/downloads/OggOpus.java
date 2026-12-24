package com.newtube.mobile.downloads;

import androidx.annotation.Nullable;

import com.newtube.mobile.downloads.FastJoin.Unsupported;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * MEETUNE: a song's Opus track as a plain Ogg Opus file (RFC 7845), which other music apps play and read
 * the tags of; YouTube serves it in WebM, which most of them take for a video. The Opus packets are
 * copied as they are, so nothing is lost. Pure Java, like {@link FastJoin}.
 */
final class OggOpus {
    private static final int CODEC_PRIVATE = 0x63A2, DISCARD_PADDING = 0x75A2;
    private static final int SERIAL = 0x4D656554;
    private static final int MAX_SEGMENTS = 255;
    /** About a second of sound a page, as opusenc writes them. */
    private static final int PAGE_SAMPLES = 48_000;

    private OggOpus() {
    }

    /**
     * Everything is read and checked before a byte is written: on {@link Unsupported} the output is untouched.
     *
     * @param picture the cover as {@link #picture} in Base64; null for none
     * @return the duration in ms
     */
    static long write(File webm, @Nullable SongTags tags, @Nullable String picture, FileChannel out,
                      FastJoin.Progress progress) throws IOException {
        try (FileInputStream stream = new FileInputStream(webm)) {
            FastJoin.Webm.Part part = FastJoin.Webm.parse(stream.getChannel());
            byte[] head = opusHead(part);
            int count = part.blocks();
            if (count == 0) {
                throw new Unsupported("no sound");
            }
            long[] start = new long[count];
            int[] length = new int[count];
            int[] samples = new int[count];
            long trim = 0; // the samples the last packet has too many
            long total = 0;
            long bytes = 0;
            for (int i = 0; i < count; i++) {
                long at = part.blockStart.get(i);
                long end = at + part.blockLength.get(i);
                if (part.in.id(at) == FastJoin.Webm.BLOCK_GROUP) {
                    long groupEnd = end;
                    for (long g = part.in.headerEnd(at); g < groupEnd; ) {
                        long id = part.in.id(g);
                        long data = part.in.headerEnd(g);
                        int size = (int) part.in.size(g + part.in.idLength(g));
                        if (id == FastJoin.Webm.BLOCK) {
                            end = data + size;
                        } else if (id == DISCARD_PADDING && i == count - 1 && size > 0 && size <= 8) {
                            int shift = 64 - 8 * size;
                            long ns = part.in.uint(data, size) << shift >> shift; // signed
                            trim = Math.max(0, Math.round(ns * 48 / 1e6));
                        }
                        g = data + size;
                    }
                }
                long payload = part.blockPatch.get(i);
                if ((part.in.at(payload + 3) & 0x06) != 0) {
                    throw new Unsupported("laced block");
                }
                start[i] = payload + 4;
                length[i] = (int) (end - start[i]);
                if (length[i] < 1 || length[i] / 255 + 1 > MAX_SEGMENTS) {
                    throw new Unsupported("packet of " + length[i] + " bytes");
                }
                samples[i] = samples(part.in.at(start[i]), length[i] > 1 ? part.in.at(start[i] + 1) : 0);
                total += samples[i];
                bytes += length[i];
            }
            trim = Math.min(trim, samples[count - 1]);

            Pages pages = new Pages(out);
            pages.packet(head);
            pages.flush(0, 2); // the stream's first page holds only this
            pages.header(comments(tags, picture));

            long granule = 0;
            long copied = 0;
            int pageSamples = 0;
            for (int i = 0; i < count; i++) {
                if (pageSamples >= PAGE_SAMPLES || pages.segments + length[i] / 255 + 1 > MAX_SEGMENTS) {
                    pages.flush(granule, 0);
                    pageSamples = 0;
                    if (!progress.onCopied(copied, bytes)) {
                        throw new StreamFetcher.CancelledException();
                    }
                }
                pages.packet(part.in.bytes(start[i], length[i]));
                granule += samples[i];
                pageSamples += samples[i];
                copied += length[i];
            }
            pages.flush(granule - trim, 4);
            int preSkip = (head[10] & 0xFF) | (head[11] & 0xFF) << 8;
            return Math.max(0, total - trim - preSkip) / 48;
        }
    }

    /** The WebM track's CodecPrivate, which is Ogg's first packet byte for byte. */
    private static byte[] opusHead(FastJoin.Webm.Part part) throws IOException {
        FastJoin.Reader r = new FastJoin.Reader(part.trackEntry);
        for (long p = r.headerEnd(0); p < part.trackEntry.length; ) {
            long data = r.headerEnd(p);
            int size = (int) r.size(p + r.idLength(p));
            if (r.id(p) == CODEC_PRIVATE) {
                byte[] head = r.bytes(data, size);
                if (size < 19 || !"OpusHead".equals(new String(head, 0, 8, StandardCharsets.US_ASCII))) {
                    break;
                }
                return head;
            }
            p = data + size;
        }
        throw new Unsupported("no OpusHead");
    }

    /** A packet's length in 48 kHz samples, from its first two bytes (RFC 6716, 3.1). */
    static int samples(int toc, int second) throws Unsupported {
        int config = toc >> 3;
        int frame = config < 12 ? new int[] {480, 960, 1920, 2880}[config & 3]
                : config < 16 ? (config & 1) == 0 ? 480 : 960
                : 120 << (config & 3);
        int code = toc & 3;
        int samples = frame * (code == 0 ? 1 : code < 3 ? 2 : second & 0x3F);
        if (samples == 0 || samples > 5760) {
            throw new Unsupported("not an Opus packet");
        }
        return samples;
    }

    /** A JPEG cover as FLAC's picture block, what METADATA_BLOCK_PICTURE holds in Base64. */
    static byte[] picture(byte[] jpeg) {
        byte[] mime = "image/jpeg".getBytes(StandardCharsets.US_ASCII);
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(32 + mime.length + jpeg.length);
        b.putInt(3).putInt(mime.length).put(mime).putInt(0); // the front cover, no description
        b.putInt(0).putInt(0).putInt(0).putInt(0); // size and colors: unknown, readers take the JPEG's
        b.putInt(jpeg.length).put(jpeg);
        return b.array();
    }

    private static byte[] comments(@Nullable SongTags tags, @Nullable String picture) {
        ByteArrayOutputStream list = new ByteArrayOutputStream();
        int count = 0;
        if (tags != null) {
            count += comment(list, "TITLE", tags.title);
            for (String artist : tags.artists) {
                count += comment(list, "ARTIST", artist);
            }
            count += comment(list, "ALBUMARTIST", tags.albumArtist);
            count += comment(list, "ALBUM", tags.album);
            count += comment(list, "DATE", tags.year);
            count += comment(list, "YEAR", tags.year); // the one Android reads
            count += comment(list, "COPYRIGHT", tags.copyright);
            count += comment(list, "ORGANIZATION", tags.label);
            count += comment(list, "TRACKNUMBER", tags.track > 0 ? String.valueOf(tags.track) : null);
        }
        count += comment(list, "METADATA_BLOCK_PICTURE", picture);

        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] magic = "OpusTags".getBytes(StandardCharsets.US_ASCII);
        b.write(magic, 0, magic.length);
        text(b, "MeeTube");
        le32(b, count);
        b.write(list.toByteArray(), 0, list.size());
        return b.toByteArray();
    }

    private static int comment(ByteArrayOutputStream b, String name, @Nullable String value) {
        if (value == null || value.isEmpty()) {
            return 0;
        }
        text(b, name + "=" + value);
        return 1;
    }

    private static void text(ByteArrayOutputStream b, String value) {
        byte[] utf8 = value.getBytes(StandardCharsets.UTF_8);
        le32(b, utf8.length);
        b.write(utf8, 0, utf8.length);
    }

    private static void le32(ByteArrayOutputStream b, long v) {
        for (int i = 0; i < 4; i++) {
            b.write((int) (v >>> (8 * i)));
        }
    }

    /** Whole packets gathered into Ogg pages. */
    private static final class Pages {
        private static final int[] CRC = new int[256];

        static {
            for (int i = 0; i < 256; i++) {
                int r = i << 24;
                for (int bit = 0; bit < 8; bit++) {
                    r = r << 1 ^ (r < 0 ? 0x04C11DB7 : 0);
                }
                CRC[i] = r;
            }
        }

        private final FileChannel mOut;
        private final byte[] mLacing = new byte[MAX_SEGMENTS];
        private final ByteArrayOutputStream mBody = new ByteArrayOutputStream();
        private int mSequence;
        int segments;

        Pages(FileChannel out) {
            mOut = out;
        }

        void packet(byte[] packet) {
            for (int left = packet.length; ; left -= 255) {
                mLacing[segments++] = (byte) Math.min(255, left);
                if (left < 255) {
                    break;
                }
            }
            mBody.write(packet, 0, packet.length);
        }

        /** A header packet of any size (the cover is in it) on pages of its own. */
        void header(byte[] packet) throws IOException {
            int full = MAX_SEGMENTS * 255;
            int at = 0;
            for (; packet.length - at >= full; at += full) {
                Arrays.fill(mLacing, (byte) 255);
                segments = MAX_SEGMENTS;
                mBody.write(packet, at, full);
                flush(-1, at > 0 ? 1 : 0); // no packet ends on this page
            }
            packet(Arrays.copyOfRange(packet, at, packet.length));
            flush(0, at > 0 ? 1 : 0);
        }

        /** @param flags 1 continues a packet, 2 the first page, 4 the last */
        void flush(long granule, int flags) throws IOException {
            ByteArrayOutputStream b = new ByteArrayOutputStream(27 + segments + mBody.size());
            b.write('O');
            b.write('g');
            b.write('g');
            b.write('S');
            b.write(0);
            b.write(flags);
            le32(b, granule);
            le32(b, granule >> 32);
            le32(b, SERIAL);
            le32(b, mSequence++);
            le32(b, 0); // the checksum, below
            b.write(segments);
            b.write(mLacing, 0, segments);
            mBody.writeTo(b);
            byte[] page = b.toByteArray();
            int crc = 0;
            for (byte value : page) {
                crc = crc << 8 ^ CRC[(crc >>> 24 ^ value) & 0xFF];
            }
            for (int i = 0; i < 4; i++) {
                page[22 + i] = (byte) (crc >>> (8 * i));
            }
            FastJoin.writeFully(mOut, page);
            mBody.reset();
            segments = 0;
        }
    }
}
