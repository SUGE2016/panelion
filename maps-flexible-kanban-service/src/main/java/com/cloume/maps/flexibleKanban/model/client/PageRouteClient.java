package com.cloume.maps.flexibleKanban.model.client;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/**
 * @ClassName PageRouteClient
 * @Description PageRouteClient客户端
 * @Author gyy
 * @Date 2023/6/14 11:21
 */

@Entity
@Data
public class PageRouteClient {

    // Published execution configuration; draft edits must not alter a running binding.
    private String handler;
    private Boolean enabled;
    @jakarta.persistence.Column(columnDefinition = "text")
    private String dataString;


    /**
     * 唯一标识id
     */
    @Id
    private String id;

    /**
     * 创建时间
     */
    @ApiModelProperty(hidden = true)
    private Long createdTime = System.currentTimeMillis();


    /**
     * 最近一次更新时间
     */
    @ApiModelProperty(hidden = true)
    private Long lastUpdateTime = System.currentTimeMillis();

    /**
     * 最近一次更新时间
     */
    @ApiModelProperty(hidden = true)
    private Boolean isRemoved = false;

    /**
     * AppId
     */
    private String appId;


    /**
     * 路由从那个page跳转
     */
    private String fromPageId;

    /**
     * panelId
     */
    private String panelId;

    /**
     * 路由跳转到那个page
     */
    private String toPageId;

    /**
     * //路由跳转绑定的那个widget
     */
    private String widgetId;

    /**
     * 路由跳转绑定的那个widget下那个事件名称
     */
    private String eventName;

    /**
     * 路由跳转的地址
     */
    private String path;

    /**
     *
     */
    private String eventType;
}
