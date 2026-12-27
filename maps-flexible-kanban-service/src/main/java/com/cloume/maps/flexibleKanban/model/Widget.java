package com.cloume.maps.flexibleKanban.model;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import lombok.Data;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Transient;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/16-14:35
 */
@Entity
@Data
@lombok.EqualsAndHashCode(callSuper = false)
public class Widget extends BaseResource{


    /**
     * 类型 catalog：{ emits, listens }
     */
    @Transient
    private JSONObject events = new JSONObject();

    /**
     * 类型 catalog JSON
     */
    private String eventsString ="{}";

    /**
     * 产物自描述：{ format, runtime, tag }
     */
    private String metaString = "{}";

    /**
     * 名称
     */
    private String name;


    /**
     * 名
     */
    private String widgetName;

    /**
     * 图标
     */
    private String image;

    /**
     * js
     */
    private String src;

    /**
     * 备注
     */
    private String comment;

    /**
     * 版本
     */
    private String version;

    /**
     * 文字描述
     */
    @Transient
    private JSONObject properties = new JSONObject();

    /**
     * 前端显示用jsonString
     */
    private String propertiesString;

    /**
     * 文字描述
     */
    private String groupName;

    /**
     * 文字描述
     */
    private String groupId;

    /**
     * 属性
     */
    @Transient
    private JSONObject styles = new JSONObject();

    /**
     * 前端显示用jsonString
     */
    private String stylesString = "{\"flex\": 1, \"width\": 100, \"height\": 100}";

    /**
     * 属性
     */
    @Transient
    private JSONObject navcomponent = new JSONObject();

    /**
     * 属性
     */
    private String navcomponentString = "{}";

    /**
     * 属性
     */
    @Transient
    private JSONArray options = new JSONArray();

    /**
     * 属性
     */
    @Column(columnDefinition = "text")
    private String optionsString = "[]";

    /**
     * 属性
     */
    private String fileSize = "";

    /**
     * 属性
     */
    @Transient
    private JSONObject controls = new JSONObject();

    /**
     * 属性
     */
    private String controlsString = "{}";
}
