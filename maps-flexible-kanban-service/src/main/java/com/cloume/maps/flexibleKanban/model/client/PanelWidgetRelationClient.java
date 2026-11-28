package com.cloume.maps.flexibleKanban.model.client;

import com.alibaba.fastjson.JSONObject;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Transient;

/**
 * @ClassName PanelWidgetRelationClient
 * @Description PanelWidgetRelationClient客户端
 * @Author gyy
 * @Date 2023/6/14 11:32
 */

@Entity
@Data
public class PanelWidgetRelationClient {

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
     * panelId
     */
    private String panelId;

    /**
     * widgetId
     */
    private String widgetId;

    /**
     * widget名称
     */
    private String widgetName;

    /**
     * dataString
     */
    @Column(columnDefinition = "text")
    private String dataString = "{}";

    /**
     * data
     */
    @Transient
    private JSONObject data;


    /**
     * data
     */
    @Transient
    private Integer index;
}
