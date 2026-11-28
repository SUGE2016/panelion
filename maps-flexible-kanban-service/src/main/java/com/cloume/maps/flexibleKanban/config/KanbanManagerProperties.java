package com.cloume.maps.flexibleKanban.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Same-origin Manager mount. Empty base = Manage menu stays off.
 */
@Data
@Component
@ConfigurationProperties(prefix = "kanban.manager")
public class KanbanManagerProperties {

    /** e.g. /manager/ . Empty = disabled. */
    private String base = "";
}
