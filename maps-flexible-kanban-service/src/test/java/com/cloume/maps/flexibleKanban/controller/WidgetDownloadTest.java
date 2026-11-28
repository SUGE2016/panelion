package com.cloume.maps.flexibleKanban.controller;

import com.cloume.maps.flexibleKanban.config.S3Config;
import com.cloume.maps.flexibleKanban.model.Widget;
import com.cloume.maps.flexibleKanban.service.IWidgetService;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WidgetDownloadTest {
    private final WidgetController controller = new WidgetController();
    private final IWidgetService widgets = mock(IWidgetService.class);
    private final S3Config storage = mock(S3Config.class);

    @BeforeEach void setup() {
        ReflectionTestUtils.setField(controller, "widgetService", widgets);
        ReflectionTestUtils.setField(controller, "s3", storage);
    }

    private void source(String src) {
        Widget widget = new Widget();
        widget.setSrc(src);
        when(widgets.find("id")).thenReturn(widget);
    }

    @Test void downloadsExactObjectBytesAndClosesStream() throws Exception {
        source("/file/script?fileName=script/dashboard.js");
        byte[] bytes = "const dashboard = {};".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        boolean[] closed = { false };
        ByteArrayInputStream input = new ByteArrayInputStream(bytes) {
            @Override public void close() throws IOException {
                closed[0] = true;
                super.close();
            }
        };
        when(storage.getFileInputStream("script/dashboard.js")).thenReturn(input);
        org.springframework.http.ResponseEntity<byte[]> result = controller.download("id");
        assertEquals(200, result.getStatusCode().value());
        assertArrayEquals(bytes, result.getBody());
        assertTrue(result.getHeaders().getFirst("Content-Disposition").contains("dashboard.js"));
        assertTrue(closed[0]);
    }

    @Test void missingWidgetReturns404() throws Exception {
        assertEquals(404, controller.download("id").getStatusCode().value());
        verifyNoInteractions(storage);
    }

    @Test void rejectsInvalidAndTraversalSources() throws Exception {
        for (String src : new String[] { null, "https://example.test/secret", "/file/script?fileName=../secret", "/file/script?fileName=..\\secret" }) {
            source(src);
            assertEquals(400, controller.download("id").getStatusCode().value());
        }
        verifyNoInteractions(storage);
    }

    @Test void storageFailureRemainsAnError() throws Exception {
        source("/file/script?fileName=script/dashboard.js");
        IOException failure = new IOException("storage unavailable");
        when(storage.getFileInputStream("script/dashboard.js")).thenThrow(failure);
        assertSame(failure, assertThrows(IOException.class, () -> controller.download("id")));
    }

    @Test void legacyLocalUploadRemainsDownloadable() throws Exception {
        Path directory = Paths.get("script");
        boolean existed = Files.exists(directory);
        Files.createDirectories(directory);
        Path file = Files.createTempFile(directory, "download-test-", ".js");
        try {
            byte[] bytes = { 1, 2, 3 };
            Files.write(file, bytes);
            source("/file/script?fileName=" + file.getFileName());
            assertArrayEquals(bytes, controller.download("id").getBody());
        } finally {
            Files.delete(file);
            if (!existed) Files.delete(directory);
        }
    }
}
