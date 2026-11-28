package com.cloume.maps.flexibleKanban.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Same-origin Creator mount. Empty base = Creator menus stay off.
 */
@Data
@Component
@ConfigurationProperties(prefix = "kanban.creator")
public class KanbanCreatorProperties {

    /** e.g. /creator/ . Empty = disabled. */
    private String base = "";
}
