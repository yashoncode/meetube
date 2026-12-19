package com.liskovsoft.smartyoutubetv2.common.misc;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public class ZipHelper2 {
    // A settings backup is a few MB of prefs. These caps only bite on a zip bomb or a
    // hostile archive handed to restore, never on a real backup.
    static final long MAX_TOTAL_EXTRACTED_BYTES = 100L * 1024 * 1024;
    static final long MAX_ENTRY_BYTES = 50L * 1024 * 1024;
    static final int MAX_ENTRIES = 10_000;

    public static void zipDirectory(File sourceDir, File zipFile) {
        try {
            ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(zipFile));
            zipFileRecursive(zos, sourceDir, sourceDir.getName() + "/");
            zos.close();
        } catch (Exception e) { e.printStackTrace(); }
    }

    private static void zipFileRecursive(ZipOutputStream zos, File file, String base) throws Exception {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    zipFileRecursive(zos, child, base + child.getName() + "/");
                }
            }
        } else {
            FileInputStream fis = new FileInputStream(file);
            zos.putNextEntry(new ZipEntry(base.substring(0, base.length() -1))); // strip "/" at the end to mark as file
            byte[] buf = new byte[8192];
            int len;
            while ((len = fis.read(buf)) > 0) zos.write(buf, 0, len);
            fis.close();
            zos.closeEntry();
        }
    }

    /**
     * Extracts a backup zip. The zip is untrusted (it can arrive via the share sheet or a
     * file manager), so: no absolute or drive-letter paths, no zip-slip outside the target,
     * no writing through a symlink, entry-count and extracted-size caps, and sign-in files
     * ({@link BackupExclusions}) are skipped so a crafted backup cannot plant an account.
     * ZipInputStream never creates symlinks (a symlink entry becomes a plain file), and the
     * symlink check below covers a link already sitting in the target tree.
     *
     * @throws IOException on a hostile or oversized archive; the caller discards the
     *                     partially extracted tree, so nothing half-restored goes live.
     */
    public static void unzip(File zipFile, File targetRoot) throws IOException {
        if (!targetRoot.isDirectory() && !targetRoot.mkdirs()) {
            throw new IOException("Cannot create restore folder: " + targetRoot);
        }
        String canonicalRoot = targetRoot.getCanonicalPath() + File.separator;
        long totalBytes = 0;
        int entries = 0;
        byte[] buffer = new byte[8192];

        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (++entries > MAX_ENTRIES) {
                    throw new IOException("Backup has too many files");
                }

                String name = entry.getName();
                if (name.startsWith("/") || name.startsWith("\\")
                        || (name.length() > 1 && name.charAt(1) == ':')) {
                    throw new IOException("Blocked absolute path in backup: " + name);
                }

                File out = new File(targetRoot, name);
                if (!out.getCanonicalPath().startsWith(canonicalRoot)) {
                    throw new IOException("Blocked Zip Slip entry: " + name);
                }

                if (BackupExclusions.isSignInEntryPath(name)) {
                    // Never restore sign-in material from a zip (planted-account guard).
                    zis.closeEntry();
                    continue;
                }

                if (entry.isDirectory()) {
                    if (isSymlink(out)) {
                        throw new IOException("Blocked symlink in backup: " + name);
                    }
                    out.mkdirs();
                } else {
                    File parent = out.getParentFile();
                    if (parent != null) {
                        parent.mkdirs();
                        // No writing through a symlinked folder already in the tree.
                        if (!parent.getCanonicalPath().startsWith(canonicalRoot)
                                && !parent.getCanonicalPath().equals(targetRoot.getCanonicalPath())) {
                            throw new IOException("Blocked symlink in backup: " + name);
                        }
                    }
                    if (isSymlink(out)) {
                        out.delete(); // replace the link itself, never write through it
                    }

                    long entryBytes = 0;
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        int len;
                        while ((len = zis.read(buffer)) > 0) {
                            entryBytes += len;
                            totalBytes += len;
                            if (entryBytes > MAX_ENTRY_BYTES || totalBytes > MAX_TOTAL_EXTRACTED_BYTES) {
                                throw new IOException("Backup is too large");
                            }
                            fos.write(buffer, 0, len);
                        }
                    }
                }
                zis.closeEntry();
            }
        }
    }

    /** True when the last path component is a symlink (canonical path leaves its folder). */
    private static boolean isSymlink(File file) throws IOException {
        File parent = file.getParentFile();
        if (parent == null) {
            return false;
        }
        return !file.getCanonicalPath().equals(parent.getCanonicalPath() + File.separator + file.getName());
    }

    public static boolean hasRootDir(File zipFile, String rootDir) {
        boolean result = false;

        try {
            ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile));
            ZipEntry entry;

            String prefix = rootDir + "/";

            while ((entry = zis.getNextEntry()) != null) {
                if (entry.getName().startsWith(prefix)) {
                    zis.closeEntry();
                    result = true;
                    break;
                }
                zis.closeEntry();
            }
            zis.close();
        } catch (Exception e) { e.printStackTrace(); }

        return result;
    }
}
