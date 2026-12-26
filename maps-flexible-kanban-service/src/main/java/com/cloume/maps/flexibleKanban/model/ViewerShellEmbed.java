package com.cloume.maps.flexibleKanban.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import lombok.Data;

@Entity
@Table(
        name = "viewer_shell_embed",
        uniqueConstraints = {@UniqueConstraint(columnNames = {"scopeKey", "menuKey"})})
@Data
@lombok.EqualsAndHashCode(callSuper = false)
public class ViewerShellEmbed extends BaseResource {
    private String scopeKey = "site";
    private String menuKey;
    private String appId;
    private String name;
    private String icon;
    private Boolean visible = true;
    private Integer sortOrder = 0;

    @Column(columnDefinition = "text")
    private String embedJson = "{}";
}
