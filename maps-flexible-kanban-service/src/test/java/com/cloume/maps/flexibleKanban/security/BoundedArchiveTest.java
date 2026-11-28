package com.cloume.maps.flexibleKanban.security;

import static org.junit.jupiter.api.Assertions.*;

import com.cloume.maps.flexibleKanban.utils.BoundedArchive;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

class BoundedArchiveTest {
    private byte[] archive(int... sizes) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (int i = 0; i < sizes.length; i++) {
                zip.putNextEntry(new ZipEntry("entry-" + i));
                zip.write(new byte[sizes[i]]);
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    @Test
    void acceptsExactEntryAndTotalLimits() throws Exception {
        assertEquals(
                2, BoundedArchive.read(new ByteArrayInputStream(archive(4, 4)), 2, 4, 8).size());
    }

    @Test
    void rejectsExcessiveEntryCount() throws Exception {
        byte[] zip = archive(0, 0, 0);
        assertThrows(
                BoundedArchive.LimitExceeded.class,
                () -> BoundedArchive.read(new ByteArrayInputStream(zip), 2, 4, 8));
    }

    @Test
    void rejectsHighlyCompressedOversizedEntry() throws Exception {
        byte[] zip = archive(100000);
        assertTrue(zip.length < 1000);
        assertThrows(
                BoundedArchive.LimitExceeded.class,
                () -> BoundedArchive.read(new ByteArrayInputStream(zip), 2, 1024, 4096));
    }

    @Test
    void rejectsCombinedDecompressedSize() throws Exception {
        byte[] zip = archive(4, 4, 4);
        assertThrows(
                BoundedArchive.LimitExceeded.class,
                () -> BoundedArchive.read(new ByteArrayInputStream(zip), 3, 4, 11));
    }
}
