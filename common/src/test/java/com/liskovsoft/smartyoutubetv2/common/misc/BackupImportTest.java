package com.liskovsoft.smartyoutubetv2.common.misc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.app.Application;
import android.content.Context;

import com.liskovsoft.sharedutils.helpers.FileHelpers;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** A zip taken in as the backup: a bad one must never cost the backup that is already here. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
public class BackupImportTest {
    private static final String PREFS = "app.id/Backup/shared_prefs/";
    private BackupAndRestoreHelper mHelper;
    private File mDir;
    private File mZip;

    @Before
    public void setUp() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        mHelper = new BackupAndRestoreHelper(context);
        mDir = FileHelpers.getExternalMediaDirectory(context);
        mZip = new File(mDir, "in.zip");
        write(new File(mDir, "data/" + PREFS + "old.xml"));
    }

    @Test
    public void goodZip_replacesBackup_andKeepsTheOldOne() throws Exception {
        for (String root : new String[] {"data/", ""}) {
            zip(root + PREFS + "new.xml");
            mHelper.unpackTempZip(mZip);
            assertTrue(root, new File(mDir, "data/" + PREFS + "new.xml").exists());
            assertFalse(root, new File(mDir, "data/" + PREFS + "old.xml").exists());
            assertFalse(root, mZip.exists());
            assertFalse(root, new File(mDir, "data.new").exists());
            assertTrue(root, new File(mDir, "data.old/" + PREFS).isDirectory());
        }
    }

    @Test
    public void badZips_changeNothing() throws Exception {
        zip("photos/a.xml");
        assertRefused();
        zip("../" + PREFS + "x.xml");
        assertRefused();
        write(mZip);
        assertRefused();
        zip(PREFS + "a.xml", PREFS + "b.xml");
        long full = mZip.length();
        for (long cut = 1; cut < full; cut += 7) {
            zip(PREFS + "a.xml", PREFS + "b.xml");
            try (RandomAccessFile file = new RandomAccessFile(mZip, "rw")) {
                file.setLength(cut);
            }
            assertRefused();
        }
    }

    private void assertRefused() {
        try {
            mHelper.unpackTempZip(mZip);
        } catch (RuntimeException expected) {
            assertTrue(new File(mDir, "data/" + PREFS + "old.xml").exists());
            assertFalse(new File(mDir, "data.new").exists());
            assertEquals(1, new File(mDir, "data").list().length);
            return;
        }
        fail("taken in");
    }

    private void zip(String... names) throws Exception {
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(mZip))) {
            for (String name : names) {
                out.putNextEntry(new ZipEntry(name));
                out.write(name.getBytes());
                out.closeEntry();
            }
        }
    }

    private static void write(File file) throws Exception {
        file.getParentFile().mkdirs();
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(1);
        }
    }
}
