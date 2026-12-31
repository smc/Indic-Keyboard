package org.smc.inputmethod.indic.languagepack;

import static org.junit.Assert.*;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class VoiceArchiveTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();
    private final VoiceArchive archive = VoiceArchive.INSTANCE;

    private static byte[] zip(Set<String> files) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (String file : files) {
                out.putNextEntry(new ZipEntry(file));
                out.write(1);
                out.closeEntry();
            }
            out.putNextEntry(new ZipEntry("NOTICE.txt"));
            out.write(2);
        }
        return bytes.toByteArray();
    }

    private static String digest(byte[] bytes) throws Exception {
        StringBuilder hash = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(bytes)) {
            hash.append(String.format("%02x", b));
        }
        return hash.toString();
    }

    @Test public void cancelDuringInstallKeepsPreviousPackAndAllowsRetry() throws Exception {
        File dir = temp.newFolder();
        Set<String> files = archive.getKoyal();
        byte[] bytes = zip(files);
        String hash = digest(bytes);
        archive.install(dir, 1, hash, files, new ByteArrayInputStream(bytes));
        java.util.concurrent.atomic.AtomicInteger checks = new java.util.concurrent.atomic.AtomicInteger();
        assertThrows(java.util.concurrent.CancellationException.class, () ->
                archive.install(dir, 2, hash, files, new ByteArrayInputStream(bytes),
                        () -> checks.incrementAndGet() == 3));
        assertEquals(1, archive.version(dir));
        assertFalse(new File(dir, "staging").exists());
        archive.install(dir, 2, hash, files, new ByteArrayInputStream(bytes));
        assertEquals(2, archive.version(dir));
    }

    @Test public void installAndUpdate() throws Exception {
        for (Set<String> files : java.util.Arrays.asList(archive.getTiny(), archive.getKoyal())) {
            File dir = temp.newFolder();
            byte[] bytes = zip(files);
            for (int version = 1; version <= 2; version++) {
                archive.install(dir, version, digest(bytes), files, new ByteArrayInputStream(bytes));
                assertEquals(version, archive.version(dir));
                assertEquals(1, dir.list().length);
                assertTrue(new File(dir, version + "/NOTICE.txt").isFile());
            }
            assertThrows(IllegalArgumentException.class, () ->
                    archive.install(dir, 1, digest(bytes), files, new ByteArrayInputStream(bytes)));
        }
    }

    @Test public void badChecksumRetainsPreviousInstallation() throws Exception {
        File dir = temp.newFolder();
        Set<String> files = archive.getKoyal();
        byte[] bytes = zip(files);
        String hash = digest(bytes);
        archive.install(dir, 1, hash, files, new ByteArrayInputStream(bytes));
        bytes[bytes.length - 1] ^= 1;
        assertThrows(IllegalArgumentException.class, () ->
                archive.install(dir, 2, hash, files, new ByteArrayInputStream(bytes)));
        assertEquals(1, archive.version(dir));
        assertFalse(new File(dir, "staging").exists());
    }

    @Test public void rejectIncompleteAndUnexpectedFiles() throws Exception {
        File dir = temp.newFolder();
        Set<String> files = new HashSet<>(archive.getKoyal());
        for (String name : new String[] { "../escape", "other.onnx", null }) {
            if (name != null) files.add(name);
            else files.remove("vocab.txt");
            byte[] bytes = zip(files);
            assertThrows(IllegalArgumentException.class, () -> archive.install(dir, 1, digest(bytes),
                    archive.getKoyal(), new ByteArrayInputStream(bytes)));
            assertEquals(0, dir.list().length);
            files.remove(name);
        }
    }

    @Test public void betaOneRetirementRequiresCompleteReplacementAndPreservesOtherPacks() throws Exception {
        File root = temp.newFolder();
        for (String code : new String[]{"en", "hi", "ml"}) {
            File old = new File(root, code + "/1");
            assertTrue(old.mkdirs());
            assertTrue(new File(old, code.equals("en") ? "encoder.ort" : "encoder-model.int8.onnx").createNewFile());
        }
        archive.retireLegacyPack(root, "hi");
        assertNull(archive.legacyPack(root, "hi"));
        assertTrue(new File(root, "hi/1/encoder-model.int8.onnx").isFile());
        String code = "en";
        File old = archive.legacyPack(root, code);
        assertNotNull(old);
        File current = new File(root, "tiny-" + code + "/1");
        assertTrue(current.mkdirs());
        java.nio.file.Files.write(new File(current, "model.tzf").toPath(), new byte[]{1});
        archive.retireLegacyPack(root, code);
        assertTrue(old.exists());
        java.nio.file.Files.write(new File(current, "vad.onnx").toPath(), new byte[]{1});
        archive.retireLegacyPack(root, code);
        assertFalse(old.exists());
        assertTrue(current.exists());
        assertNull(archive.legacyPack(root, "ml"));
        assertTrue(new File(root, "ml/1").exists());
    }
}
