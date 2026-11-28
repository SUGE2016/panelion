package com.cloume.maps.flexibleKanban.security.access;

import com.cloume.maps.flexibleKanban.dao.*;
import com.cloume.maps.flexibleKanban.model.*;

import org.springframework.stereotype.Component;

/** Resolves ancestry from stored resources, never from caller-asserted app IDs. */
@Component
public class AppResources {
    public final AppRepository apps;
    public final UserRepository users;
    public final WidgetRepository catalog;
    public final PageRepository pages;
    public final PanelForPageRepository panels;
    public final PanelWidgetRelationRepository widgets;
    public final PageRouteRepository routes;

    public AppResources(
            WidgetRepository c,
            UserRepository u,
            AppRepository a,
            PageRepository p,
            PanelForPageRepository n,
            PanelWidgetRelationRepository w,
            PageRouteRepository r) {
        catalog = c;
        users = u;
        apps = a;
        pages = p;
        panels = n;
        widgets = w;
        routes = r;
    }

    public String page(String id) {
        return pages.findById(required(id))
                .map(MapsPage::getAppId)
                .orElseThrow(AppResources::missing);
    }

    public String panel(String id) {
        return page(
                panels.findById(required(id))
                        .map(PanelForPage::getPageId)
                        .orElseThrow(AppResources::missing));
    }

    public String widget(String id) {
        return panel(
                widgets.findById(required(id))
                        .map(PanelWidgetRelation::getPanelId)
                        .orElseThrow(AppResources::missing));
    }

    public String route(String id) {
        return routes.findById(required(id))
                .map(PageRoute::getAppId)
                .orElseThrow(AppResources::missing);
    }

    public static String required(String id) {
        if (id == null || id.isBlank()) throw missing();
        return id;
    }

    public static RuntimeException missing() {
        return new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.FORBIDDEN, "Resource unavailable");
    }

    public static void same(String a, String b) {
        if (!java.util.Objects.equals(a, b)) AppAccess.deny();
    }
}
