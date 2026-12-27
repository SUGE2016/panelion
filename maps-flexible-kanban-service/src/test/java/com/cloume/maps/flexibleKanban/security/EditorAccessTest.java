package com.cloume.maps.flexibleKanban.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.cloume.maps.flexibleKanban.dao.AppRepository;
import com.cloume.maps.flexibleKanban.handler.HandlerRegistry;
import com.cloume.maps.flexibleKanban.model.App;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;
import com.cloume.maps.flexibleKanban.security.access.AppAccessController;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

class EditorAccessTest {
    @Test
    void checksBothGrantsAndSupportsDisabledConfiguration() {
        AppAccess access = mock(AppAccess.class);
        AppRepository apps = mock(AppRepository.class);
        when(apps.findById("app")).thenReturn(Optional.of(new App()));
        assertEquals(
                false,
                new AppAccessController(access, apps, mock(HandlerRegistry.class), "")
                        .editor("app")
                        .get("enabled"));
        verify(access).current();
        verify(access).require("app", AppAccess.Operation.read);
        verify(access).require("app", AppAccess.Operation.edit);
    }

    @Test
    void rejectsUnsafeUrlsAndRemovedApplications() {
        AppAccess access = mock(AppAccess.class);
        AppRepository apps = mock(AppRepository.class);
        App app = new App();
        when(apps.findById("app")).thenReturn(Optional.of(app));
        for (String url :
                new String[] {
                    "javascript:alert(1)",
                    "http://external.example/red/",
                    "https://user:pass@example.com/",
                    "https://example.com/?token=x",
                    "https://example.com/#x"
                })
            assertThrows(
                    ResponseStatusException.class,
                    () ->
                            new AppAccessController(access, apps, mock(HandlerRegistry.class), url)
                                    .editor("app"));
        app.setIsRemoved(true);
        assertThrows(
                ResponseStatusException.class,
                () ->
                        new AppAccessController(
                                        access,
                                        apps,
                                        mock(HandlerRegistry.class),
                                        "https://flows.example/red/")
                                .editor("app"));
    }

    @Test
    void acceptsHttpsAndLocalDevelopmentOrigins() {
        AppAccess access = mock(AppAccess.class);
        AppRepository apps = mock(AppRepository.class);
        when(apps.findById("app")).thenReturn(Optional.of(new App()));
        for (String url : new String[] {"https://flows.example/red/", "http://127.0.0.1:1880/red/"})
            assertEquals(
                    url,
                    new AppAccessController(access, apps, mock(HandlerRegistry.class), url)
                            .editor("app")
                            .get("url"));
    }
}
