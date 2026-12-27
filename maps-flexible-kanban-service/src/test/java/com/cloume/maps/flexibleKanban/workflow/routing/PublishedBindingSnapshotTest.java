package com.cloume.maps.flexibleKanban.workflow.routing;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.cloume.maps.flexibleKanban.dao.*;
import com.cloume.maps.flexibleKanban.handler.HandlerDescriptor;
import com.cloume.maps.flexibleKanban.handler.HandlerRegistry;
import com.cloume.maps.flexibleKanban.model.*;
import com.cloume.maps.flexibleKanban.model.client.*;
import com.cloume.maps.flexibleKanban.security.access.AppAccess;
import com.cloume.maps.flexibleKanban.service.Impl.AppServiceImpl;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

class PublishedBindingSnapshotTest {
    @Test
    void publicationCopiesExecutionConfigurationAndPageAncestryWithoutSharingDraftState() {
        AppServiceImpl service = new AppServiceImpl();
        AppAccess access = mock(AppAccess.class);
        when(access.handlerScope("app"))
                .thenReturn(new AppAccess.HandlerScope(false, java.util.Set.of("double-quantity")));
        ReflectionTestUtils.setField(service, "appAccess", access);
        HandlerRegistry registry = mock(HandlerRegistry.class);
        HandlerRegistry.Catalog catalog = mock(HandlerRegistry.Catalog.class);
        when(registry.catalog()).thenReturn(catalog);
        when(catalog.require(access.handlerScope("app"), "double-quantity"))
                .thenReturn(HandlerDescriptor.workflow("double-quantity", "Double"));
        ReflectionTestUtils.setField(service, "handlerRegistry", registry);
        AppRepository apps = mock(AppRepository.class);
        AppClientRepository publishedApps = mock(AppClientRepository.class);
        PageRepository pages = mock(PageRepository.class);
        PageRouteRepository routes = mock(PageRouteRepository.class);
        PageRouteClientRepository publishedRoutes = mock(PageRouteClientRepository.class);
        PanelForPageRepository panels = mock(PanelForPageRepository.class);
        ReflectionTestUtils.setField(service, "appRepository", apps);
        ReflectionTestUtils.setField(service, "appClientRepository", publishedApps);
        ReflectionTestUtils.setField(service, "pageRepository", pages);
        ReflectionTestUtils.setField(service, "pageRouteRepository", routes);
        ReflectionTestUtils.setField(service, "pageRouteClientRepository", publishedRoutes);
        ReflectionTestUtils.setField(service, "panelForPageRepository", panels);
        ReflectionTestUtils.setField(
                service, "pageClientRepository", mock(PageClientRepository.class));
        App app = new App();
        app.setId("app");
        app.setReleaseVersion(2);
        MapsPage page = new MapsPage();
        page.setId("page");
        page.setAppId("app");
        PageRoute binding = new PageRoute();
        binding.setId("binding");
        binding.setAppId("app");
        binding.setPageId("page");
        binding.setWidgetId("button");
        binding.setEventName("calculate");
        binding.setHandler("double-quantity");
        binding.setEnabled(true);
        binding.setDataString("{\"inputs\":{\"quantity\":\"input\"}}");
        when(apps.getOne("app")).thenReturn(app);
        when(publishedApps.findById("app")).thenReturn(Optional.empty());
        when(pages.findAllByAppId("app")).thenReturn(List.of(page));
        when(routes.findAllByAppIdAndPageId("app", "page")).thenReturn(List.of(binding));
        when(panels.findAllByPageId("page")).thenReturn(List.of());
        service.publishApp("app");
        verify(registry).catalog();
        verify(routes).findAllByAppIdAndPageId("app", "page");
        ArgumentCaptor<PageRouteClient> saved = ArgumentCaptor.forClass(PageRouteClient.class);
        verify(publishedRoutes).save(saved.capture());
        ArgumentCaptor<AppClient> savedApp = ArgumentCaptor.forClass(AppClient.class);
        verify(publishedApps).save(savedApp.capture());
        assertEquals(3, savedApp.getValue().getReleaseVersion());
        assertEquals("page", saved.getValue().getFromPageId());
        assertEquals("app", saved.getValue().getAppId());
        assertEquals("button", saved.getValue().getWidgetId());
        assertEquals("double-quantity", saved.getValue().getHandler());
        assertTrue(saved.getValue().getEnabled());
        assertEquals(binding.getDataString(), saved.getValue().getDataString());
        binding.setHandler("draft-only-change");
        binding.setEnabled(false);
        binding.setDataString("{}");
        assertEquals("double-quantity", saved.getValue().getHandler());
        assertTrue(saved.getValue().getEnabled());
        assertNotEquals(binding.getDataString(), saved.getValue().getDataString());
    }
}
