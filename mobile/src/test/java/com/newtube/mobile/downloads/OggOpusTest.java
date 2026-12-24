package com.newtube.mobile.downloads;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

public class OggOpusTest {
    @Rule public final TemporaryFolder tmp = new TemporaryFolder();

    /** The page chain is sound, the tags and a cover over many pages survive, and each packet is YouTube's own. */
    @Test
    public void rewrapsYouTubesOpus() throws Exception {
        File webm = new File(OggOpusTest.class.getResource("/fastjoin/audio.webm").toURI());
        SongTags tags = new SongTags();
        tags.title = "Título";
        tags.artists.add("One");
        tags.artists.add("Two");
        tags.track = 7;
        byte[] jpeg = new byte[200_000];
        Arrays.fill(jpeg, (byte) 0x5A);
        File out = tmp.newFile();
        long ms;
        try (FileOutputStream stream = new FileOutputStream(out)) {
            ms = OggOpus.write(webm, tags, Base64.getEncoder().encodeToString(OggOpus.picture(jpeg)),
                    stream.getChannel(), (bytes, total) -> true);
        }

        List<byte[]> packets = new ArrayList<>();
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        byte[] file = Files.readAllBytes(out.toPath());
        ByteBuffer b = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        long granule = 0;
        int sequence = 0;
        int flags = 0;
        for (int at = 0; at < file.length; ) {
            assertEquals("OggS", new String(file, at, 4, StandardCharsets.US_ASCII));
            flags = file[at + 5];
            assertEquals(sequence == 0, (flags & 2) != 0);
            assertEquals(packet.size() > 0, (flags & 1) != 0);
            assertEquals(sequence++, b.getInt(at + 18));
            int segments = file[at + 26] & 0xFF;
            int data = at + 27 + segments;
            boolean ends = false;
            for (int s = 0; s < segments; s++) {
                int size = file[at + 27 + s] & 0xFF;
                packet.write(file, data, size);
                data += size;
                if (size < 255) {
                    packets.add(packet.toByteArray());
                    packet.reset();
                    ends = true;
                }
            }
            long position = b.getLong(at + 6);
            assertTrue(ends ? position >= granule : position == -1);
            granule = ends ? position : granule;
            int crc = b.getInt(at + 22);
            b.putInt(at + 22, 0);
            assertEquals(crc(file, at, data), crc);
            at = data;
        }
        assertEquals(4, flags & 4);

        assertEquals("OpusHead", new String(packets.get(0), 0, 8, StandardCharsets.US_ASCII));
        String comments = new String(packets.get(1), StandardCharsets.UTF_8);
        for (String comment : new String[] {"TITLE=Título", "ARTIST=One", "ARTIST=Two", "TRACKNUMBER=7"}) {
            assertTrue(comment, comments.contains(comment));
        }
        byte[] picture = Base64.getDecoder().decode(comments.substring(comments.indexOf("PICTURE=") + 8));
        assertArrayEquals(jpeg, Arrays.copyOfRange(picture, picture.length - jpeg.length, picture.length));

        try (FileInputStream in = new FileInputStream(webm)) {
            FastJoin.Webm.Part part = FastJoin.Webm.parse(in.getChannel());
            assertEquals(part.blocks(), packets.size() - 2);
            for (int i = 0; i < part.blocks(); i++) {
                byte[] sound = packets.get(i + 2);
                assertArrayEquals(part.in.bytes(part.blockPatch.get(i) + 4, sound.length), sound);
            }
            long lastMs = part.blockTime.get(part.blocks() - 1) * part.timecodeScale / 1_000_000;
            assertEquals(lastMs + 20, ms, 25);
            assertEquals(ms, granule / 48, 10); // the granule counts the pre-skip too
        }
    }

    @Test
    public void readsAPacketsLength() throws Exception {
        assertEquals(960, OggOpus.samples(0xFC, 0)); // CELT 20 ms, one frame
        assertEquals(120, OggOpus.samples(0xE0, 0)); // CELT 2.5 ms
        assertEquals(960, OggOpus.samples(0x78, 0)); // hybrid 20 ms
        assertEquals(2880, OggOpus.samples(0x18, 0)); // SILK 60 ms
        assertEquals(1920, OggOpus.samples(0xFD, 0)); // two frames
        assertEquals(2880, OggOpus.samples(0xFF, 3)); // as many as the second byte says
    }

    private static int crc(byte[] file, int from, int to) {
        int crc = 0;
        for (int i = from; i < to; i++) {
            crc ^= file[i] << 24;
            for (int bit = 0; bit < 8; bit++) {
                crc = crc << 1 ^ (crc < 0 ? 0x04C11DB7 : 0);
            }
        }
        return crc;
    }
}
