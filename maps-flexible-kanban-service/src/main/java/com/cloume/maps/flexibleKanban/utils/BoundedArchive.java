package com.cloume.maps.flexibleKanban.utils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Reads application packages with limits on decompressed bytes and entry count. */
public final class BoundedArchive {
    private BoundedArchive() {}

    public static final class LimitExceeded extends IOException {
        public LimitExceeded(String message) {
            super(message);
        }
    }

    public static Map<String, byte[]> read(
            InputStream input, int maxEntries, int maxEntryBytes, int maxTotalBytes)
            throws IOException {
        Map<String, byte[]> result = new LinkedHashMap<>();
        int count = 0;
        long total = 0;
        byte[] buffer = new byte[8192];
        try (ZipInputStream zip = new ZipInputStream(input)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++count > maxEntries) throw new LimitExceeded("Too many archive entries");
                // Directory entries must also be read under the same byte budget.
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                int length;
                while ((length = zip.read(buffer)) != -1) {
                    if (length > maxEntryBytes - bytes.size() || length > maxTotalBytes - total) {
                        throw new LimitExceeded("Archive decompressed size exceeds limit");
                    }
                    bytes.write(buffer, 0, length);
                    total += length;
                }
                if (!entry.isDirectory()) {
                    String name = entry.getName().replace('\\', '/');
                    if (result.putIfAbsent(name, bytes.toByteArray()) != null) {
                        throw new IOException("Duplicate archive entry");
                    }
                }
                zip.closeEntry();
            }
        }
        return result;
    }
}
