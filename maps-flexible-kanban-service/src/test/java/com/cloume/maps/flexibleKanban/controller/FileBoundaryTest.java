package com.cloume.maps.flexibleKanban.controller;

import com.cloume.maps.flexibleKanban.config.S3Config;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FileBoundaryTest {
    @Test void rejectsTraversalAndAbsolutePaths() {
        for (String name : new String[] { "../secret", "/etc/passwd", "..\\secret", "..", "" }) {
            assertThrows(ResponseStatusException.class, () -> FileController.localFile("script", name));
        }
    }

    @Test void uploadRejectsUnknownDirectory() {
        FileController controller = new FileController();
        MockMultipartFile file = new MockMultipartFile("file", "a.js", "text/plain", new byte[] { 1 });
        assertThrows(ResponseStatusException.class, () -> controller.upImg(file, "../outside", null));
        assertThrows(ResponseStatusException.class, () -> controller.upload(file, "../outside"));
    }

    @Test void scriptPreservesCommentsAndNewlines() throws Exception {
        FileController controller = new FileController();
        S3Config storage = mock(S3Config.class);
        ReflectionTestUtils.setField(controller, "s3", storage);
        String script = "// comment\nwindow.widget = {};\n";
        when(storage.getFileInputStream("script/demo.js"))
                .thenReturn(new ByteArrayInputStream(script.getBytes(StandardCharsets.UTF_8)));
        assertEquals(script, controller.downloadScript("script/demo.js", new MockHttpServletResponse()).getResult());
    }

    @Test void localScriptPreservesNewlinesAndRejectsSymlinkEscape() throws Exception {
        Path directory = Paths.get("script");
        boolean existed = Files.exists(directory);
        Files.createDirectories(directory);
        Path file = Files.createTempFile(directory, "boundary-", ".js");
        Path outside = Files.createTempFile("outside-", ".js");
        Path link = directory.resolve("link-" + outside.getFileName());
        try {
            String script = "// comment\nwindow.widget = {};\n";
            Files.write(file, script.getBytes(StandardCharsets.UTF_8));
            assertEquals(script, new FileController().getJS(file.getFileName().toString(), new MockHttpServletResponse()).getResult());
            Files.createSymbolicLink(link, outside);
            assertThrows(ResponseStatusException.class, () -> FileController.localFile("script", link.getFileName().toString()));
        } finally {
            Files.deleteIfExists(link); Files.delete(file); Files.delete(outside);
            if (!existed) Files.delete(directory);
        }
    }
}
