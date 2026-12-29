package com.liskovsoft.smartyoutubetv2.common.misc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ZipHelper2Test {
    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void unzip_validArchiveExtractsFiles() throws Exception {
        File zip = tmp.newFile("valid.zip");
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(zip))) {
            zos.putNextEntry(new ZipEntry("data/hello.txt"));
            zos.write("hello".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        File target = tmp.newFolder("out");
        ZipHelper2.unzip(zip, target);

        File extracted = new File(target, "data/hello.txt");
        assertTrue(extracted.isFile());
        assertEquals("hello", new String(Files.readAllBytes(extracted.toPath()), StandardCharsets.UTF_8));
    }

    @Test
    public void unzip_zipSlipThrowsAndDoesNotWriteOutside() throws Exception {
        File zip = tmp.newFile("slip.zip");
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(zip))) {
            zos.putNextEntry(new ZipEntry("../evil.txt"));
            zos.write("pwned".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        File target = tmp.newFolder("safe");
        File escaped = new File(target.getParentFile(), "evil.txt");

        assertThrows(UncheckedIOException.class, () -> ZipHelper2.unzip(zip, target));
        assertFalse(escaped.exists());
    }
}
