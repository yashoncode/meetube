package com.newtube.mobile.downloads;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;

public class PartialPlayTest {
    @Test
    public void mp4StopsAfterTheLastWholeBox() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        box(out, "ftyp", 24);
        box(out, "moov", 100);
        box(out, "moof", 50);
        box(out, "mdat", 1000);
        File file = write(out.toByteArray());
        assertEquals(174, PartialPlay.wholeFragments(file, 1000)); // the mdat is cut: stop at its start
        assertEquals(124, PartialPlay.wholeFragments(file, 173));
        assertEquals(1174, PartialPlay.wholeFragments(file, 1174));
        assertEquals(0, PartialPlay.wholeFragments(file, 4));
    }

    @Test
    public void webmStopsAfterTheLastWholeClusterInTheSegment() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, (byte) 0x84, 1, 2, 3, 4}); // EBML header, 4 bytes
        out.write(new byte[]{0x18, 0x53, (byte) 0x80, 0x67, 0x01, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF,
                (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF}); // Segment, unknown size
        int segmentData = out.size(); // 21
        out.write(new byte[]{0x15, 0x49, (byte) 0xA9, 0x66, (byte) 0x82, 0, 0}); // Info, 2 bytes: ends at 28
        out.write(new byte[]{0x1F, 0x43, (byte) 0xB6, 0x75, 0x40, 0x64}); // Cluster, 100 bytes: ends at 134
        out.write(new byte[100]);
        out.write(new byte[]{0x1F, 0x43, (byte) 0xB6, 0x75, 0x40, 0x64}); // Cluster: ends at 240
        out.write(new byte[100]);
        File file = write(out.toByteArray());
        assertEquals(segmentData, PartialPlay.wholeFragments(file, 25));
        assertEquals(28, PartialPlay.wholeFragments(file, 133));
        assertEquals(134, PartialPlay.wholeFragments(file, 239));
        assertEquals(240, PartialPlay.wholeFragments(file, 240));
    }

    @Test
    public void contiguousStopsAtTheFirstMissingChunk() throws IOException {
        File part = write(new byte[40]);
        assertEquals(40, PartialPlay.contiguous(part)); // no record: fetched in order
        Files.write(ParallelFetch.sidecar(part).toPath(), "c1 0 40 10\n0\n1\n3\n".getBytes());
        assertEquals(20, PartialPlay.contiguous(part));
    }

    private static void box(ByteArrayOutputStream out, String type, int size) throws IOException {
        out.write(ByteBuffer.allocate(4).putInt(size).array());
        out.write(type.getBytes());
        out.write(new byte[size - 8]);
    }

    private static File write(byte[] bytes) throws IOException {
        File dir = Files.createTempDirectory("partial").toFile();
        File file = new File(dir, "x.video");
        Files.write(file.toPath(), bytes);
        return file;
    }
}
