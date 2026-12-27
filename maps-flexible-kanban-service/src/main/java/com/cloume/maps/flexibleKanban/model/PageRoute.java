package com.cloume.maps.flexibleKanban.model;

import com.alibaba.fastjson.JSONObject;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.Getter;

import jakarta.persistence.Entity;
import jakarta.persistence.Transient;

/**
 * @ClassName PageRoute
 * @Description
 * @Author gyy
 * @Date 2022/9/30 14:41
 */

@Entity
@Data
@lombok.EqualsAndHashCode(callSuper = false)
public class PageRoute extends BaseResource {

    /**
     * panelId
     */
    private String panelId;

    /**
     * 路由跳转绑定的那个widget下那个事件名称
     */
    private String eventName;

    /**
     * 事件处理器（注册表名：navigate / refresh / service 或流程 name）
     */
    @jakarta.persistence.Column(name = "handler")
    private String handler;

    /**
     * 绑定是否执行。null 视为启用。
     */
    private Boolean enabled = true;

    /**
     * 用户信息
     */
    private String userId;

    /**
     * 存储app的数据
     */
    @Getter(onMethod = @__( @JsonIgnore))//返回前端时影藏作用
    private String targetString = "{}";

    /**
     * 存储app的数据
     * "target": {
     * "appId": "4028816f865815300186b4f93f2b0076",
     * "pageId": "4028816f865815300186b4f93f2b0076",
     * "widgetId": "4028816f86e851db0187080ccbae002a"
     * }
     */
    @Transient
    private JSONObject target = new JSONObject();

    /**
     * AppId
     */
    @Getter(onMethod = @__( @JsonIgnore))
    private String appId;

    /**
     * page id
     */
    @Getter(onMethod = @__( @JsonIgnore))
    private String pageId;

    /**
     * //路由跳转绑定的那个widget
     */
    @Getter(onMethod = @__( @JsonIgnore))
    private String widgetId;

    /**
     * 存储app的数据
     */
    @Getter(onMethod = @__( @JsonIgnore))
    @jakarta.persistence.Column(columnDefinition = "text")
    private String dataString = "{}";

    /**
     * 存储app的数据
     * "data": { "pageId": "...", "targets": ["..."] }
     */
    @Transient
    private JSONObject data = new JSONObject();
}
