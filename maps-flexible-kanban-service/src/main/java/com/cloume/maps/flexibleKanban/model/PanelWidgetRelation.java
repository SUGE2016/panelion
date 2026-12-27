package com.cloume.maps.flexibleKanban.model;

import com.alibaba.fastjson.JSONObject;
import lombok.Data;

import jakarta.persistence.Entity;
import jakarta.persistence.Transient;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/20-15:54
 */
@Entity
@Data
@lombok.EqualsAndHashCode(callSuper = false)
public class PanelWidgetRelation extends BaseResource{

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
